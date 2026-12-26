package com.kbi.etl.application.service.extraction;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPOutputStream;

/** Lines of text, compressed in memory. */
final class PartFile {

  private final ByteArrayOutputStream compressed = new ByteArrayOutputStream();
  private final GZIPOutputStream out;
  private int records;
  private int size;

  PartFile() {
    try {
      out = new GZIPOutputStream(compressed);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  void add(String line) {
    byte[] bytes = (line + '\n').getBytes(StandardCharsets.UTF_8);
    try {
      out.write(bytes);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    records++;
    size += bytes.length;
  }

  int records() {
    return records;
  }

  /** The text so far, in bytes before compression. */
  int size() {
    return size;
  }

  /** Ends the file and gives its content. */
  byte[] close() {
    try {
      out.close();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return compressed.toByteArray();
  }
}
