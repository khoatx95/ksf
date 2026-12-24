package com.kbi.factory.adapter.out.scaffold;

import com.kbi.factory.application.port.out.StarterLibrary;
import com.kbi.factory.domain.model.Scaffold;
import com.kbi.factory.domain.model.ScaffoldFile;
import com.kbi.factory.domain.model.StarterRef;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import tools.jackson.databind.json.JsonMapper;

/**
 * The starters that the release carries on its class path, from the repository's {@code starters}
 * directory. {@code index.json} names the versions; the first is the one new projects get.
 */
public final class ClasspathStarterLibrary implements StarterLibrary {

  private static final String ROOT = "/starters/";

  private final Scaffold latest;

  /** Reads the starter once: it cannot change while this release runs. */
  public ClasspathStarterLibrary() {
    JsonMapper json = JsonMapper.builder().build();
    StarterRef starter = json.readValue(text("index.json"), Index[].class)[0].ref();
    String directory = starter.id() + "/" + starter.version() + "/";
    Manifest manifest = json.readValue(text(directory + "starter.json"), Manifest.class);
    List<ScaffoldFile> files =
        manifest.files().stream()
            .map(path -> new ScaffoldFile(path, text(directory + path)))
            .toList();
    this.latest = new Scaffold(starter, files, manifest.locked());
  }

  @Override
  public Scaffold latest() {
    return latest;
  }

  private static String text(String resource) {
    try (InputStream source =
        Objects.requireNonNull(
            ClasspathStarterLibrary.class.getResourceAsStream(ROOT + resource), resource)) {
      return new String(source.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private record Index(String id, String version) {

    StarterRef ref() {
      return new StarterRef(id, version);
    }
  }

  private record Manifest(List<String> files, List<String> locked) {}
}
