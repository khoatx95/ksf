package com.kbi.sandbox.adapter.out.docker;

import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import com.kbi.sandbox.domain.model.PhaseResult;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import tools.jackson.databind.JsonNode;

/** The containers of sandboxes: none has a capability or a way to gain one. */
public final class Containers {

  /** The end of a log, which is what matters of a long one. */
  private static final int LOG_KEPT = 256 * 1024;

  private static final Duration POLL = Duration.ofMillis(500);

  private final DockerApi docker;
  private final SandboxSettings settings;

  /** The containers of the engine, made as the settings say. */
  public Containers(DockerApi docker, SandboxSettings settings) {
    this.docker = docker;
    this.settings = settings;
  }

  /** What every container of a sandbox gets, on its network. */
  Map<String, Object> hostConfig(String network, Map<String, String> tmpfs) {
    SandboxSettings.Limits limits = settings.limits();
    Map<String, Object> host = new HashMap<>();
    host.put("NetworkMode", network);
    host.put("CapDrop", List.of("ALL"));
    host.put("SecurityOpt", List.of("no-new-privileges"));
    host.put("Memory", limits.memoryBytes());
    // As much swap as memory means none.
    host.put("MemorySwap", limits.memoryBytes());
    host.put("NanoCpus", limits.nanoCpus());
    host.put("PidsLimit", limits.processes());
    host.put("Tmpfs", tmpfs);
    if (!limits.runtime().isEmpty()) {
      host.put("Runtime", limits.runtime());
    }
    return host;
  }

  /** Creates a container and answers its ID. */
  String create(String name, Map<String, Object> specification) {
    return docker.post("/containers/create?name=" + name, specification).path("Id").asString();
  }

  void start(String id) {
    docker.post("/containers/" + id + "/start");
  }

  /** Waits until the database container says it is ready. */
  void awaitHealthy(String id) {
    Instant deadline = Instant.now().plus(settings.limits().databaseStart());
    while (Instant.now().isBefore(deadline)) {
      JsonNode state = state(id);
      if ("healthy".equals(state.path("Health").path("Status").asString(""))) {
        return;
      }
      if (!state.path("Running").asBoolean()) {
        break;
      }
      pause();
    }
    throw new SandboxUnavailableException("The throwaway database did not start");
  }

  /** Waits for the container to end, stops it at the limit, and reads how it ended. */
  PhaseResult finish(String id, Duration limit) {
    Instant deadline = Instant.now().plus(limit);
    JsonNode state = state(id);
    while (state.path("Running").asBoolean() && Instant.now().isBefore(deadline)) {
      pause();
      state = state(id);
    }
    boolean timedOut = state.path("Running").asBoolean();
    if (timedOut) {
      docker.post("/containers/" + id + "/kill");
      state = state(id);
    }
    return new PhaseResult(
        state.path("ExitCode").asInt(),
        timedOut,
        state.path("OOMKilled").asBoolean(),
        docker.stream("/containers/" + id + "/logs?stdout=true&stderr=true", Containers::tail));
  }

  /** Removes the container, running or not, with its anonymous volumes. */
  void remove(String id) {
    docker.delete("/containers/" + id + "?force=true&v=true");
  }

  private JsonNode state(String id) {
    return docker.get("/containers/" + id + "/json").path("State");
  }

  private static void pause() {
    try {
      TimeUnit.MILLISECONDS.sleep(POLL.toMillis());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new SandboxUnavailableException("The runner is stopping", e);
    }
  }

  private static String tail(InputStream log) {
    byte[] kept = new byte[LOG_KEPT * 2];
    int length = 0;
    try {
      for (int read = log.read(kept, 0, kept.length);
          read >= 0;
          read = log.read(kept, length, kept.length - length)) {
        length += read;
        if (length == kept.length) {
          System.arraycopy(kept, LOG_KEPT, kept, 0, LOG_KEPT);
          length = LOG_KEPT;
        }
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    byte[] end = Arrays.copyOfRange(kept, Math.max(0, length - LOG_KEPT), length);
    return new String(end, StandardCharsets.UTF_8).replace("\r\n", "\n");
  }
}
