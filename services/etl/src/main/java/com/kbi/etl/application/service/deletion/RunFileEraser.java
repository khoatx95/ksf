package com.kbi.etl.application.service.deletion;

import com.kbi.etl.application.model.result.ExtractionManifest;
import com.kbi.etl.application.model.result.LakeObject;
import com.kbi.etl.application.model.result.LakePart;
import com.kbi.etl.application.model.result.StoredObject;
import com.kbi.etl.application.port.out.ExtractionDocuments;
import com.kbi.etl.application.port.out.LakeStore;
import com.kbi.etl.application.service.deletion.StoreKeeper.Erased;
import com.kbi.etl.domain.exception.StepFailedException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Takes the records of a person out of the files of extractions. */
final class RunFileEraser {

  private static final Pattern RUN = Pattern.compile("^.*/run_id=[0-9a-f-]{36}/");
  private static final String ENDING = ".jsonl.gz";

  private final LakeStore lake;
  private final ExtractionDocuments documents;

  RunFileEraser(LakeStore lake, ExtractionDocuments documents) {
    this.lake = lake;
    this.documents = documents;
  }

  /** A run that wrote nothing for so long will not go on. */
  private static final Duration ABANDONED = Duration.ofDays(1);

  /** What to look for, and whether to delete it. */
  record Search(String column, String identifier, Instant at, boolean isDeleting) {}

  private record Rest(List<LakePart> parts, List<String> replaced, long erased) {}

  /** Looks into all runs below the folder; one that is not finished is looked at next time. */
  Erased erase(String folder, Search search) {
    Map<String, List<StoredObject>> runs = new TreeMap<>();
    for (StoredObject object : lake.objects(folder)) {
      Matcher run = RUN.matcher(object.key());
      if (run.find()) {
        runs.computeIfAbsent(run.group(), name -> new ArrayList<>()).add(object);
      }
    }
    long records = 0;
    boolean isFinished = true;
    for (Map.Entry<String, List<StoredObject>> run : runs.entrySet()) {
      List<String> keys = run.getValue().stream().map(StoredObject::key).toList();
      if (!keys.contains(run.getKey() + ExtractionManifest.NAME)
          && run.getValue().stream()
              .anyMatch(object -> object.modifiedAt().isAfter(search.at().minus(ABANDONED)))) {
        isFinished = false;
      } else {
        records += eraseRun(run.getKey(), keys, search);
      }
    }
    return new Erased(records, isFinished && records == 0);
  }

  private long eraseRun(String folder, List<String> keys, Search search) {
    String manifestKey = folder + ExtractionManifest.NAME;
    Optional<ExtractionManifest> manifest =
        lake.read(manifestKey)
            .map(text -> documents.manifest(new String(text, StandardCharsets.UTF_8)));
    long erased = 0;
    Set<String> known = new HashSet<>();
    if (manifest.isPresent()) {
      Rest valid = without(folder, manifest.get().parts(), "/", search);
      Rest rejected = without(folder, manifest.get().rejected(), "/record/", search);
      erased = valid.erased() + rejected.erased();
      manifest.get().parts().forEach(part -> known.add(folder + part.name()));
      manifest.get().rejected().forEach(part -> known.add(folder + part.name()));
      if (erased > 0 && search.isDeleting()) {
        lake.put(
            manifestKey,
            documents
                .write(manifest.get().with(valid.parts(), rejected.parts()))
                .getBytes(StandardCharsets.UTF_8));
        // Only now does nobody need them: a loader compares the files with the manifest.
        valid.replaced().forEach(lake::delete);
        rejected.replaced().forEach(lake::delete);
      }
    }
    // Files of a run that is not finished, or that an interrupted erasure left.
    for (String key : keys) {
      if (key.endsWith(ENDING) && !known.contains(key)) {
        long found =
            lines(key).stream()
                .filter(line -> isAbout(line, "/", search) || isAbout(line, "/record/", search))
                .count();
        if (found > 0 && search.isDeleting()) {
          lake.delete(key);
        }
        erased += found;
      }
    }
    return erased;
  }

  /** The parts without the person, those that change under new names. */
  private Rest without(String folder, List<LakePart> parts, String pointer, Search search) {
    List<LakePart> kept = new ArrayList<>();
    List<String> replaced = new ArrayList<>();
    long erased = 0;
    for (LakePart part : parts) {
      List<String> lines = lines(folder + part.name());
      List<String> rest = lines.stream().filter(line -> !isAbout(line, pointer, search)).toList();
      if (rest.size() == lines.size()) {
        kept.add(part);
        continue;
      }
      erased += lines.size() - rest.size();
      if (search.isDeleting()) {
        String name =
            part.name().replace(ENDING, "-" + UUID.randomUUID().toString().substring(0, 8))
                + ENDING;
        LakeObject stored = lake.put(folder + name, compressed(rest));
        kept.add(new LakePart(name, rest.size(), stored.bytes(), stored.sha256()));
        replaced.add(folder + part.name());
      }
    }
    return new Rest(kept, replaced, erased);
  }

  /** A record that does not say whom it is about is the person's if it has the identifier. */
  private boolean isAbout(String line, String pointer, Search search) {
    return documents
        .text(line, pointer + search.column())
        .map(value -> value.equals(search.identifier()))
        .orElseGet(() -> line.contains(search.identifier()));
  }

  private List<String> lines(String key) {
    byte[] content = lake.read(key).orElse(new byte[0]);
    if (content.length == 0) {
      return List.of();
    }
    try (GZIPInputStream text = new GZIPInputStream(new ByteArrayInputStream(content))) {
      return new String(text.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
    } catch (IOException e) {
      throw new StepFailedException("The file " + key + " cannot be read", e);
    }
  }

  private static byte[] compressed(List<String> lines) {
    ByteArrayOutputStream content = new ByteArrayOutputStream();
    try (GZIPOutputStream out = new GZIPOutputStream(content)) {
      for (String line : lines) {
        out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return content.toByteArray();
  }
}
