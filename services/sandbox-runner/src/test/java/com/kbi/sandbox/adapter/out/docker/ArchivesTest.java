package com.kbi.sandbox.adapter.out.docker;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.sandbox.domain.model.ProjectFile;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.junit.jupiter.api.Test;

class ArchivesTest {

  @Test
  void archivesTheProjectWithItsDirectoriesOwnedByTheBuildUser() throws IOException {
    byte[] archive =
        Archives.tar(Archives.project(List.of(new ProjectFile("src/main/A.java", "class A {}"))));

    List<String> entries = new ArrayList<>();
    try (TarArchiveInputStream tar = new TarArchiveInputStream(new ByteArrayInputStream(archive))) {
      for (TarArchiveEntry entry = tar.getNextEntry(); entry != null; entry = tar.getNextEntry()) {
        entries.add(entry.getName() + " " + entry.getLongUserId());
      }
    }

    assertThat(entries)
        .containsExactly(
            "work/ 1000", "work/src/ 1000", "work/src/main/ 1000", "work/src/main/A.java 1000");
    assertThat(Archives.firstFile(new ByteArrayInputStream(archive)))
        .hasValue("class A {}".getBytes(StandardCharsets.UTF_8));
  }
}
