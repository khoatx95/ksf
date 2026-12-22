package com.kbi.factory.domain.model;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Arrays;
import org.jspecify.annotations.Nullable;

/**
 * The bytes of an input or artifact. They are wrapped, not copied: an artifact may be 64 MiB, so
 * whoever wraps an array gives it up and never changes it afterwards.
 */
public final class Content {

  private final byte[] bytes;

  private Content(byte[] bytes) {
    this.bytes = bytes;
  }

  /** Takes ownership of the array. */
  public static Content wrap(byte[] bytes) {
    return new Content(bytes);
  }

  /** The number of bytes. */
  public long size() {
    return bytes.length;
  }

  /** A new stream over the bytes, without copying them. */
  public InputStream stream() {
    return new ByteArrayInputStream(bytes);
  }

  /** A copy of the bytes. */
  public byte[] toByteArray() {
    return bytes.clone();
  }

  @Override
  public boolean equals(@Nullable Object other) {
    return other instanceof Content content && Arrays.equals(bytes, content.bytes);
  }

  @Override
  public int hashCode() {
    return Arrays.hashCode(bytes);
  }

  /** The size only: content never reaches a log. */
  @Override
  public String toString() {
    return "Content[" + bytes.length + " bytes]";
  }
}
