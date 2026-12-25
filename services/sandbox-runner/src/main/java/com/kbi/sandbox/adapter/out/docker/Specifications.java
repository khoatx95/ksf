package com.kbi.sandbox.adapter.out.docker;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** What the engine is asked to create for one build: its database, builders and labels. */
final class Specifications {

  private static final String DATA = "/var/lib/postgresql/data";

  private final SandboxSettings settings;
  private final Containers containers;
  private final String name;

  Specifications(SandboxSettings settings, Containers containers, String name) {
    this.settings = settings;
    this.containers = containers;
    this.name = name;
  }

  Map<String, Object> database() {
    Map<String, Object> host =
        containers.hostConfig(
            name, Map.of(DATA, "rw,mode=1777", "/var/run/postgresql", "rw,mode=1777"));
    return Map.of(
        "Image", settings.images().database(),
        "User", "postgres",
        // Only this sandbox's containers reach it, and it lives as long as one build.
        "Env", List.of("POSTGRES_HOST_AUTH_METHOD=trust", "PGDATA=" + DATA + "/pgdata"),
        "Healthcheck",
            Map.of(
                "Test", List.of("CMD", "pg_isready", "-h", "127.0.0.1", "-U", "postgres"),
                "Interval", Duration.ofMillis(500).toNanos(),
                "Retries", 120),
        "Labels", labels(),
        "HostConfig", host,
        "NetworkingConfig",
            Map.of("EndpointsConfig", Map.of(name, Map.of("Aliases", List.of("db")))));
  }

  Map<String, Object> builder(String script) {
    return builder(script, List.of());
  }

  /** A builder that also gets the variables, each written NAME=value. */
  Map<String, Object> builder(String script, List<String> variables) {
    List<String> environment =
        new ArrayList<>(
            List.of(
                "HOME=/tmp",
                // The Maven image copies its defaults there at the start.
                "MAVEN_CONFIG=/tmp/.m2",
                "SPRING_DATASOURCE_URL=jdbc:postgresql://db:5432/postgres",
                "SPRING_DATASOURCE_USERNAME=postgres"));
    environment.addAll(variables);
    return Map.of(
        "Image",
        settings.images().build(),
        "User",
        Archives.USER + ":" + Archives.USER,
        "Cmd",
        List.of("sh", "-c", script),
        "Env",
        environment,
        "WorkingDir",
        "/tmp",
        "Tty",
        true,
        "Labels",
        labels(),
        "HostConfig",
        containers.hostConfig(name, Map.of()));
  }

  /** A scanner reads the files and nothing else: it has no network. */
  Map<String, Object> scanner(String image, String script) {
    return Map.of(
        "Image", image,
        "User", Archives.USER + ":" + Archives.USER,
        // The images have their tool as the entry point.
        "Entrypoint", List.of("sh", "-c"),
        "Cmd", List.of(script),
        "Env", List.of("HOME=/tmp"),
        "WorkingDir", "/tmp",
        "Tty", true,
        "Labels", labels(),
        "HostConfig", containers.hostConfig("none", Map.of()));
  }

  Map<String, String> labels() {
    return Map.of(DockerSandbox.LABEL, settings.scope());
  }
}
