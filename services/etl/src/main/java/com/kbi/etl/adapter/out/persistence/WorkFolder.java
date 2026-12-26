package com.kbi.etl.adapter.out.persistence;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** A folder for one job, which is gone afterwards. */
final class WorkFolder implements AutoCloseable {

  private static final Logger LOG = LoggerFactory.getLogger(WorkFolder.class);

  private final Path path;

  WorkFolder(Path parent) throws IOException {
    Files.createDirectories(parent);
    this.path = Files.createTempDirectory(parent, "job-");
  }

  Path path() {
    return path;
  }

  @Override
  public void close() {
    try (Stream<Path> files = Files.walk(path)) {
      for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
        Files.delete(file);
      }
    } catch (IOException e) {
      LOG.atWarn().addKeyValue("file.path", path).setCause(e).log("a folder cannot be removed");
    }
  }
}
