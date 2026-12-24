package com.kbi.factory.adapter.out.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.factory.domain.model.CodeChange;
import com.kbi.factory.domain.model.SourceFile;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The document that the parts of a change add up to (PRD-008 FR-003). */
class JsonCodeDocumentReaderTest {

  private final JsonCodeDocumentReader reader = new JsonCodeDocumentReader();

  @Test
  void readsFilesDeletionsAndLibraries() {
    assertThat(
            reader.read(
                "{\"files\":[{\"path\":\"src/a\",\"content\":\"x\"}],"
                    + "\"deletions\":[\"src/b\"],\"libraries\":[]}"))
        .contains(
            new CodeChange(List.of(new SourceFile("src/a", "x")), List.of("src/b"), List.of()));
    assertThat(reader.read("{\"libraries\":null}"))
        .contains(new CodeChange(List.of(), List.of(), null));
  }

  @Test
  void refusesAnythingElse() {
    for (String document :
        List.of(
            "",
            "not json",
            "[]",
            "{} {}",
            "{\"other\":1}",
            "{\"files\":{}}",
            "{\"files\":[\"src/a\"]}",
            "{\"files\":[{\"path\":\"src/a\"}]}",
            "{\"files\":[{\"path\":\"src/a\",\"content\":1}]}",
            "{\"files\":[{\"path\":\"src/a\",\"content\":\"\",\"mode\":\"0777\"}]}",
            "{\"deletions\":[1]}",
            "{\"libraries\":\"org.example:money\"}",
            "{\"deletions\":[],\"deletions\":[]}")) {
      assertThat(reader.read(document)).as(document).isEmpty();
    }
  }
}
