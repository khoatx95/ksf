package com.kbi.sandbox.support;

import com.github.dockerjava.zerodep.ZerodepDockerHttpClient;
import com.kbi.sandbox.adapter.out.docker.Containers;
import com.kbi.sandbox.adapter.out.docker.DockerApi;
import com.kbi.sandbox.adapter.out.docker.DockerSandbox;
import com.kbi.sandbox.adapter.out.docker.DockerSession;
import com.kbi.sandbox.adapter.out.docker.SandboxSettings;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/** The Docker engine of the test run, and a stand-in for the library mirror on it. */
public final class Engine {

  /** A small image with a shell, used as the database and to stand in for the build image. */
  public static final String IMAGE =
      "postgres:17-alpine@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73";

  private static final String LABEL = "com.kbi.sandbox";

  private Engine() {}

  /** Where the engine of the test run answers. */
  public static URI host() {
    return DockerClientFactory.instance().getTransportConfig().getDockerHost();
  }

  /** The runner's view of the engine at {@code host}. */
  public static DockerApi api(URI host) {
    return new DockerApi(new ZerodepDockerHttpClient.Builder().dockerHost(host).build());
  }

  /** A sandbox on the engine, wired as bootstrap wires it. */
  public static DockerSandbox sandbox(DockerApi docker, SandboxSettings settings) {
    Containers containers = new Containers(docker, settings);
    return new DockerSandbox(
        docker,
        settings,
        containers,
        name -> new DockerSession(docker, containers, settings, name));
  }

  /** A container that only listens on port 8080, as the mirror does. */
  public static GenericContainer<?> mirror() {
    return new GenericContainer<>(DockerImageName.parse(IMAGE))
        .withCommand("sh", "-c", "while true; do nc -l -p 8080 </dev/null >/dev/null; done");
  }

  /** The containers and networks that runners of the scope left behind. */
  public static List<String> leftovers(String scope) {
    var client = DockerClientFactory.instance().client();
    Stream<String> containers =
        client
            .listContainersCmd()
            .withShowAll(true)
            .withLabelFilter(Map.of(LABEL, scope))
            .exec()
            .stream()
            .map(container -> "container " + container.getId());
    Stream<String> networks =
        client.listNetworksCmd().withFilter("label", List.of(LABEL + "=" + scope)).exec().stream()
            .map(network -> "network " + network.getName());
    return Stream.concat(containers, networks).toList();
  }
}
