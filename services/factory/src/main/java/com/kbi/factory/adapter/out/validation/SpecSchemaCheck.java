package com.kbi.factory.adapter.out.validation;

import com.kbi.factory.application.model.result.SpecCheck;
import com.kbi.factory.domain.model.OpenQuestion;
import com.kbi.factory.domain.model.SpecOutline;
import com.kbi.factory.domain.model.SubmissionError;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Checks a spec against its schema and reads what names each part of it. */
final class SpecSchemaCheck {

  private final JsonMapper mapper = JsonMapper.builder().build();
  private final String schemaText = ClasspathSchemas.read("factory/spec.schema.json");
  private final Schema schema =
      SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
          .getSchema(mapper.readTree(schemaText));

  String schema() {
    return schemaText;
  }

  SpecCheck check(String spec) {
    JsonNode document;
    try {
      document = mapper.readTree(spec);
    } catch (JacksonException e) {
      return new SpecCheck(List.of(new SubmissionError("spec#", "Not a JSON document")), null);
    }
    List<SubmissionError> errors =
        schema.validate(document).stream()
            .map(error ->
                new SubmissionError("spec#" + error.getInstanceLocation(), error.getMessage()))
            .toList();
    return errors.isEmpty()
        ? new SpecCheck(errors, outline(document))
        : new SpecCheck(errors, null);
  }

  private static SpecOutline outline(JsonNode document) {
    List<OpenQuestion> questions = new ArrayList<>();
    for (JsonNode question : document.path("openQuestions")) {
      questions.add(
          new OpenQuestion(
              question.path("question").asString(), question.path("answer").asString()));
    }
    return new SpecOutline(
        texts(document, "entities", "name"),
        texts(document, "rules", "id"),
        texts(document, "useCases", "name"),
        questions);
  }

  private static List<String> texts(JsonNode document, String list, String field) {
    List<String> texts = new ArrayList<>();
    for (JsonNode item : document.path(list)) {
      texts.add(item.path(field).asString());
    }
    return texts;
  }
}
