package com.kbi.sandbox.adapter.out.docker;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The containers of one build: what was made, to be removed with it, and their files. */
final class BuildContainers {

  private final DockerApi docker;
  private final Containers containers;
  private final String mirrorUrl;
  private final String name;
  private final List<String> created = new ArrayList<>();

  BuildContainers(DockerApi docker, Containers containers, String mirrorUrl, String name) {
    this.docker = docker;
    this.containers = containers;
    this.mirrorUrl = mirrorUrl;
    this.name = name;
  }

  /** A new container of the build. */
  String create(String part, Map<String, Object> specification) {
    String id = containers.create(name + part, specification);
    created.add(id);
    return id;
  }

  /** Every container made so far. */
  List<String> ids() {
    return List.copyOf(created);
  }

  /** Puts the files and the settings that name the mirror under /tmp of the container. */
  void copy(String id, Map<String, byte[]> entries) {
    String mirror =
        "<settings><mirrors><mirror><id>sandbox</id><mirrorOf>*</mirrorOf><url>"
            + mirrorUrl
            + "/central</url></mirror></mirrors></settings>";
    entries.put("settings.xml", mirror.getBytes(StandardCharsets.UTF_8));
    docker.putArchive("/containers/" + id + "/archive?path=/tmp", Archives.tar(entries));
  }

  /** One file of the container; empty when it has none there. */
  Optional<byte[]> read(String id, String path) {
    String archive = "/containers/" + id + "/archive?path=" + path;
    return docker.exists(archive) ? docker.stream(archive, Archives::firstFile) : Optional.empty();
  }
}
