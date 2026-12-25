package com.kbi.sandbox.adapter.out.docker;

import com.kbi.sandbox.application.port.out.SandboxSession;
import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import com.kbi.sandbox.domain.model.MutationResult;
import com.kbi.sandbox.domain.model.PhaseResult;
import com.kbi.sandbox.domain.model.ProjectFile;
import com.kbi.sandbox.domain.model.ScanResult;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** One build's network, database and containers. */
public final class DockerSession implements SandboxSession {

  private static final Logger LOG = LoggerFactory.getLogger(DockerSession.class);

  private final DockerApi docker;
  private final Containers containers;
  private final SandboxSettings settings;
  private final String name;
  private final Specifications specifications;
  private final BuildContainers own;
  private final ReviewPhases review;
  private Optional<byte[]> artifact = Optional.empty();

  /** The session of the build with this name, which names everything the build makes. */
  public DockerSession(
      DockerApi docker, Containers containers, SandboxSettings settings, String name) {
    this.docker = docker;
    this.containers = containers;
    this.settings = settings;
    this.name = name;
    this.specifications = new Specifications(settings, containers, name);
    this.own = new BuildContainers(docker, containers, settings.mirrorUrl(), name);
    this.review = new ReviewPhases(own, containers, settings, specifications);
  }

  /** The network with the mirror, and the database, ready. */
  public void prepare() {
    docker.post(
        "/networks/create",
        Map.of(
            "Name",
            name,
            // No route out, and no address of the host on it either.
            "Internal",
            true,
            "Options",
            Map.of("com.docker.network.bridge.gateway_mode_ipv4", "isolated"),
            "Labels",
            specifications.labels()));
    docker.post(
        "/networks/" + name + "/connect",
        Map.of(
            "Container",
            settings.mirrorContainer(),
            "EndpointConfig",
            Map.of("Aliases", List.of("mirror"))));
    String database = own.create("-database", specifications.database());
    containers.start(database);
    containers.awaitHealthy(database);
  }

  @Override
  public PhaseResult build(List<ProjectFile> files, Duration limit) {
    String id = own.create("-build", specifications.builder(settings.commands().build()));
    own.copy(id, Archives.project(files));
    containers.start(id);
    PhaseResult result = containers.finish(id, limit);
    if (result.succeeded()) {
      artifact = own.read(id, "/tmp/work/" + settings.commands().artifact());
    }
    return result;
  }

  @Override
  public PhaseResult test(List<ProjectFile> files, Duration limit) {
    String id = own.create("-test", specifications.builder(settings.commands().test()));
    Map<String, byte[]> entries = Archives.project(files);
    artifact.ifPresent(bytes -> entries.put("work/" + settings.commands().artifact(), bytes));
    own.copy(id, entries);
    containers.start(id);
    return containers.finish(id, limit);
  }

  @Override
  public ScanResult scan(List<ProjectFile> files, Duration limit) {
    return review.scan(files, limit);
  }

  @Override
  public MutationResult mutate(List<ProjectFile> files, List<String> rules, Duration limit) {
    return review.mutate(files, rules, limit);
  }

  @Override
  public void close() {
    own.ids().forEach(id -> attempt("container " + id, () -> containers.remove(id)));
    attempt(
        "network " + name,
        () -> {
          DockerSandbox.disconnect(docker, name, settings.mirrorContainer());
          docker.delete("/networks/" + name);
        });
  }

  private static void attempt(String what, Runnable removal) {
    try {
      removal.run();
    } catch (SandboxUnavailableException e) {
      // The next start of the service removes it.
      LOG.atWarn().addKeyValue("sandbox.part", what).setCause(e).log("not removed");
    }
  }
}
