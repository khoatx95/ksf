package com.kbi.sandbox.adapter.out.docker;

import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import com.kbi.sandbox.domain.model.ProjectFile;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;

/** The tar archives that the engine takes into and gives out of a container. */
final class Archives {

  /** The user of the build containers, who owns what is copied in. */
  static final int USER = 1000;

  private static final int DIRECTORY = 0755;
  private static final int FILE = 0644;
  private static final String SCAN_IGNORE = ".semgrepignore";
  private static final int LONGEST_FILE = 32 * 1024 * 1024;

  private Archives() {}

  /** The entries of a project below {@code work/}. */
  static Map<String, byte[]> project(List<ProjectFile> files) {
    Map<String, byte[]> entries = new LinkedHashMap<>();
    files.forEach(
        file -> entries.put("work/" + file.path(), file.text().getBytes(StandardCharsets.UTF_8)));
    return entries;
  }

  /**
   * The project as the security scanner reads it: the project's own lists of files to skip are left
   * out, and an empty one replaces the scanner's default list, which skips tests and more.
   */
  static Map<String, byte[]> scanned(List<ProjectFile> files) {
    Map<String, byte[]> entries =
        project(files.stream().filter(file -> !file.path().endsWith(SCAN_IGNORE)).toList());
    entries.put("work/" + SCAN_IGNORE, new byte[0]);
    return entries;
  }

  /** An archive of the files, with their directories, all owned by the build user. */
  static byte[] tar(Map<String, byte[]> files) {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (TarArchiveOutputStream tar = new TarArchiveOutputStream(bytes, "UTF-8")) {
      tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
      for (String directory : directories(files.keySet())) {
        add(tar, directory, DIRECTORY, new byte[0]);
      }
      for (Map.Entry<String, byte[]> file : files.entrySet()) {
        add(tar, file.getKey(), FILE, file.getValue());
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return bytes.toByteArray();
  }

  /** The content of the first file of an archive. */
  static Optional<byte[]> firstFile(InputStream archive) {
    try (TarArchiveInputStream tar = new TarArchiveInputStream(archive)) {
      for (TarArchiveEntry entry = tar.getNextEntry(); entry != null; entry = tar.getNextEntry()) {
        if (entry.isFile()) {
          if (entry.getSize() > LONGEST_FILE) {
            throw new SandboxUnavailableException("A file of the sandbox is too large to read");
          }
          return Optional.of(tar.readAllBytes());
        }
      }
      return Optional.empty();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static Set<String> directories(Set<String> files) {
    Set<String> directories = new LinkedHashSet<>();
    for (String file : files) {
      for (int slash = file.indexOf('/'); slash > 0; slash = file.indexOf('/', slash + 1)) {
        directories.add(file.substring(0, slash + 1));
      }
    }
    return directories;
  }

  private static void add(TarArchiveOutputStream tar, String name, int mode, byte[] content)
      throws IOException {
    TarArchiveEntry entry = new TarArchiveEntry(name);
    entry.setMode(mode);
    entry.setUserId(USER);
    entry.setGroupId(USER);
    entry.setSize(content.length);
    tar.putArchiveEntry(entry);
    tar.write(content);
    tar.closeArchiveEntry();
  }
}
