package com.kbi.etl.adapter.in.web.extraction;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.support.ApiTest;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The schemas of the sources through the API (PRD-017 FR-005). */
class SchemaApiIT extends ApiTest {

  @Test
  void keepsEveryVersion() throws Exception {
    String path = "/v1/sources/" + registered("typed") + "/schema";
    getPath(reader(), path).andExpect(status().isNotFound());
    putJson(admin(), path, "{\"type\":\"object\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(1));
    putJson(admin(), path, "{\"type\":\"object\",\"required\":[\"id\"]}")
        .andExpect(jsonPath("$.version").value(2));
    getPath(reader(), path)
        .andExpect(jsonPath("$.version").value(2))
        .andExpect(jsonPath("$.schema.required[0]").value("id"));
  }

  @Test
  void answersInTheFormOfTheContract() throws Exception {
    String path = "/v1/sources/" + registered("typed") + "/schema";
    putJson(admin(), path, "{\"type\":\"object\"}")
        .andExpect(jsonPath("$.length()").value(4))
        .andExpect(jsonPath("$.schema.type").value("object"))
        .andExpect(jsonPath("$.changedAt").isString())
        .andExpect(jsonPath("$.changedBy").isString());
  }

  @Test
  void refusesWhatIsNoSchema() throws Exception {
    String path = "/v1/sources/" + registered("typed") + "/schema";
    for (String body :
        List.of(
            "[]",
            "{\"type\":\"string\"}",
            "{\"type\":\"object\",\"properties\":{\"a\":{\"pattern\":\"[\"}}}",
            "{\"type\":\"object\",\"properties\":{\"a\":{\"$ref\":\"#/$defs/none\"}}}",
            "{\"type\":\"object\",\"$schema\":\"http://json-schema.org/draft-07/schema#\"}",
            "{\"type\":\"object\",\"required\":7}",
            "{\"type\":\"object\",\"properties\":{\"a\":{\"$ref\":\"https://evil.test/s\"}}}",
            "{\"type\":\"object\",\"properties\":{\"a\":{\"$ref\":\"file:///etc/passwd\"}}}")) {
      putJson(admin(), path, body)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_SCHEMA"));
    }
    putJson(operator(), path, "{\"type\":\"object\"}").andExpect(status().isForbidden());
    putJson(admin(), "/v1/sources/none/schema", "{\"type\":\"object\"}")
        .andExpect(status().isNotFound());
  }

  @Test
  @Tag("INPUT-01")
  void refusesNullCharactersInEveryBody() throws Exception {
    String path = "/v1/sources/" + registered("typed") + "/schema";
    for (String body :
        List.of(
            "{\"type\":\"object\",\"title\":\"a\\u0000b\"}",
            "{\"type\":\"object\",\"\\\\\\u0000\":1}")) {
      putJson(admin(), path, body)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }
    putJson(admin(), path, "{\"type\":\"object\",\"title\":\"a\\\\u0000b\"}")
        .andExpect(status().isOk());
  }
}
