package com.kbi.etl.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/** HashiCorp Vault at a pinned image, with an AppRole that may only read below {@code etl/}. */
public final class VaultServer {

  private static final String IMAGE =
      "hashicorp/vault:1.21@sha256:"
          + "4e33b126a59c0c333b76fb4e894722462659a6bec7c48c9ee8cea56fccfd2569";
  private static final int PORT = 8200;
  private static final String ROOT_TOKEN = UUID.randomUUID().toString();

  private static @Nullable VaultServer shared;

  private final GenericContainer<?> container;
  private final String roleId;
  private final String secretId;

  private VaultServer() {
    container =
        new GenericContainer<>(DockerImageName.parse(IMAGE))
            .withEnv("VAULT_DEV_ROOT_TOKEN_ID", ROOT_TOKEN)
            .withEnv("VAULT_TOKEN", ROOT_TOKEN)
            .withEnv("VAULT_ADDR", "http://127.0.0.1:8200")
            .withEnv("SKIP_SETCAP", "true")
            .withExposedPorts(PORT)
            .waitingFor(Wait.forHttp("/v1/sys/health").forPort(PORT));
    container.start();
    run(
        "echo 'path \"secret/data/etl/*\" { capabilities = [\"read\"] }' | vault policy write etl -"
            + " && vault auth enable approle"
            + " && vault write auth/approle/role/etl token_policies=etl token_ttl=1h"
            + " && echo 'path \"secret/data/etl/captures/*\" { capabilities = [\"read\"] }'"
            + " | vault policy write etl-connect -"
            + " && vault write auth/approle/role/etl-connect token_policies=etl-connect"
            + " role_id=etl-connect token_ttl=5m");
    roleId = run("vault read -field=role_id auth/approle/role/etl/role-id");
    secretId = run("vault write -f -field=secret_id auth/approle/role/etl/secret-id");
  }

  /** The Vault shared by the tests of one JVM; started on first use. */
  public static synchronized VaultServer shared() {
    if (shared == null) {
      shared = new VaultServer();
    }
    return shared;
  }

  /** Points the application at this Vault. */
  public void register(DynamicPropertyRegistry registry) {
    registry.add("etl.vault.url", this::url);
    registry.add("etl.vault.role-id", () -> roleId);
    registry.add("etl.vault.secret-id", () -> secretId);
  }

  /** A credential of Kafka Connect, which may read only what is captured. */
  public String connectSecretId() {
    return run("vault write -f -field=secret_id auth/approle/role/etl-connect/secret-id");
  }

  /** The address of the server. */
  public String url() {
    return "http://" + container.getHost() + ":" + container.getMappedPort(PORT);
  }

  /** Stores the next version of a credential; {@code fields} are name=value pairs. */
  public void put(String path, String... fields) {
    run("vault kv put secret/" + path + " " + String.join(" ", fields));
  }

  /** Revokes every token that the AppRole has issued. */
  public void revokeTokens() {
    run("vault token revoke -mode=path auth/approle");
  }

  private String run(String script) {
    try {
      var result = container.execInContainer("sh", "-c", script);
      if (result.getExitCode() != 0) {
        throw new IllegalStateException(result.getStderr());
      }
      return result.getStdout().strip();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }
}
