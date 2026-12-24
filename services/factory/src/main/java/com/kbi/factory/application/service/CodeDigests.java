package com.kbi.factory.application.service;

import com.kbi.factory.application.port.out.ContentDigester;
import com.kbi.factory.domain.model.CodeChange;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.ProjectTree;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The digests of code. Each is over every text with its length, so no two different contents share
 * one.
 */
final class CodeDigests {

  private final ContentDigester digester;

  CodeDigests(ContentDigester digester) {
    this.digester = digester;
  }

  /** Of the document that parts add up to. */
  ContentDigest document(String document) {
    return digester.digest(Content.wrap(document.getBytes(StandardCharsets.UTF_8)));
  }

  /** Of everything a request in one piece asked to store. */
  ContentDigest request(int baseVersion, CodeChange change) {
    List<String> texts = new ArrayList<>();
    texts.add("whole");
    texts.add(Integer.toString(baseVersion));
    texts.add(Integer.toString(change.files().size()));
    change
        .files()
        .forEach(file -> {
          texts.add(file.path());
          texts.add(file.text());
        });
    texts.add(Integer.toString(change.deletions().size()));
    texts.addAll(change.deletions());
    List<String> libraries = change.libraries();
    if (libraries != null) {
      texts.add("libraries");
      texts.addAll(libraries);
    }
    return of(texts);
  }

  /** Of everything a request in parts asked to store. */
  ContentDigest parted(int baseVersion, String documentDigest) {
    return of(List.of("parts", Integer.toString(baseVersion), documentDigest));
  }

  /** Of a whole project with the libraries it wants. */
  ContentDigest tree(ProjectTree tree, List<String> libraries) {
    List<String> texts = new ArrayList<>();
    texts.add(Integer.toString(tree.files().size()));
    tree.files()
        .forEach((path, text) -> {
          texts.add(path);
          texts.add(text);
        });
    texts.addAll(libraries);
    return of(texts);
  }

  private ContentDigest of(List<String> texts) {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      for (String text : texts) {
        byte[] encoded = text.getBytes(StandardCharsets.UTF_8);
        out.writeInt(encoded.length);
        out.write(encoded);
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return digester.digest(Content.wrap(bytes.toByteArray()));
  }
}
