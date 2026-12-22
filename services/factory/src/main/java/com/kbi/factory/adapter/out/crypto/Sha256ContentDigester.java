package com.kbi.factory.adapter.out.crypto;

import com.kbi.factory.application.port.out.ContentDigester;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.ContentDigest;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** SHA-256 digests with the JDK. */
public final class Sha256ContentDigester implements ContentDigester {

  private static final int BUFFER_BYTES = 8192;

  @Override
  public ContentDigest digest(Content content) {
    try (InputStream stream = content.stream()) {
      MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
      byte[] buffer = new byte[BUFFER_BYTES];
      for (int read = stream.read(buffer); read >= 0; read = stream.read(buffer)) {
        sha256.update(buffer, 0, read);
      }
      return new ContentDigest(HexFormat.of().formatHex(sha256.digest()));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("Every Java runtime has SHA-256", e);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
