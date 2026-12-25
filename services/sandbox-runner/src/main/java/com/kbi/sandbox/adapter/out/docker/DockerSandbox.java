package com.kbi.sandbox.adapter.out.docker;

import com.kbi.sandbox.application.port.out.Sandbox;
import com.kbi.sandbox.application.port.out.SandboxSession;
import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * Sandboxes as Docker containers on a network of their own without a route out: only the throwaway
 * database and the library mirror are on it (DEC-023, PRD-009 NFR-002).
 */
public final class DockerSandbox implements Sandbox {

  /** Marks everything a runner makes, with the runner's scope as the value. */
  static final String LABEL = "com.kbi.sandbox";

  private final DockerApi docker;
  private final SandboxSettings settings;
  private final Containers containers;
  private final SessionFactory sessions;

  /** Makes sandboxes with the engine behind the API. */
  public DockerSandbox(
      DockerApi docker, SandboxSettings settings, Containers containers, SessionFactory sessions) {
    this.docker = docker;
    this.settings = settings;
    this.containers = containers;
    this.sessions = sessions;
  }

  @Override
  public SandboxSession open(UUID buildId) {
    settings.needed().forEach(this::ensureImage);
    String name = "sandbox-" + settings.scope() + "-" + buildId;
    DockerSession session = sessions.named(name);
    try {
      session.prepare();
    } catch (RuntimeException e) {
      session.close();
      throw e;
    }
    return session;
  }

  @Override
  public void removeLeftovers() {
    String filter = DockerApi.labelFilter(LABEL + "=" + settings.scope());
    for (JsonNode container : docker.get("/containers/json?all=true&" + filter)) {
      containers.remove(container.path("Id").asString());
    }
    for (JsonNode network : docker.get("/networks?" + filter)) {
      String id = network.path("Id").asString();
      disconnect(docker, id, settings.mirrorContainer());
      docker.delete("/networks/" + id);
    }
  }

  /** Takes the mirror off the network; one that is not on it is left as it is. */
  static void disconnect(DockerApi docker, String network, String container) {
    try {
      docker.post("/networks/" + network + "/disconnect", Map.of("Container", container));
    } catch (SandboxUnavailableException expected) {
      // A mirror that is not on the network cannot be taken off it. Removing the network fails
      // if something else is still on it, and that is reported.
    }
  }

  private void ensureImage(String image) {
    if (!docker.exists("/images/" + image + "/json")) {
      docker.post("/images/create?fromImage=" + URLEncoder.encode(image, StandardCharsets.UTF_8));
      // The engine answers 200 also when the pull fails, so ask again.
      if (!docker.exists("/images/" + image + "/json")) {
        throw new SandboxUnavailableException("The image could not be pulled: " + image);
      }
    }
  }
}
