package com.kbi.etl.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.adapter.in.web.mapping.CursorCodec;
import com.kbi.etl.support.ApiTest;
import com.kbi.etl.support.Contract;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/** The registry through its API (PRD-015). */
class SourceApiIT extends ApiTest {

  @Test
  @Tag("API-001")
  @Tag("API-007")
  @Tag("CONTRACT-001")
  @Tag("CONTRACT-002")
  @Tag("CONTRACT-003")
  @Tag("CONTRACT-004")
  void registersSourceAndReadsItBack() throws Exception {
    String name = unique("orders");
    MvcResult created =
        register(admin(), name, definition("credentialPath", "\"etl/sources/orders\""))
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", "/v1/sources/" + name))
            .andExpect(jsonPath("$.version").value(1))
            .andReturn();
    assertThat(Contract.violations(created)).isEmpty();

    MvcResult read =
        getPath(reader(), "/v1/sources/" + name).andExpect(status().isOk()).andReturn();
    assertThat(Contract.violations(read)).isEmpty();
    assertThat(body(read)).isEqualTo(body(created));
    assertThat(body(read).at("/definition/credentialPath").asString())
        .isEqualTo("etl/sources/orders");
  }

  @Test
  @DisplayName("AC-002: a new schedule makes version 2 and version 1 stays readable")
  @Tag("DB-003")
  @Tag("DB-010")
  void keepsEveryVersion() throws Exception {
    String name = registered("orders", "options", "{\"page.size\":\"50\"}");

    change(admin(), name, 1, definition("schedule", "\"30 2 * * *\""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(2));

    getPath(reader(), "/v1/sources/" + name)
        .andExpect(jsonPath("$.definition.schedule").value("30 2 * * *"))
        .andExpect(jsonPath("$.definition.options").isEmpty());
    MvcResult first =
        getPath(reader(), "/v1/sources/" + name + "/versions/1")
            .andExpect(jsonPath("$.definition.schedule").value("0 * * * *"))
            .andExpect(jsonPath("$.definition.options['page.size']").value("50"))
            .andReturn();
    assertThat(Contract.violations(first)).isEmpty();
    getPath(reader(), "/v1/sources/" + name + "/versions/3").andExpect(status().isNotFound());
  }

  @Test
  @DisplayName("AC-004: endpoints without TLS, off the list or leading inside are refused")
  @Tag("INPUT-11")
  void refusesEndpointsThatAreNotAllowed() throws Exception {
    for (String endpoint :
        List.of(
            "https://evil.test/data",
            "https://169.254.169.254/latest/meta-data",
            "https://10.0.0.1/",
            "https://[::1]/",
            // The wildcard covers it, but it leads to the loopback address.
            "https://inside.localhost/data")) {
      MvcResult refused =
          register(admin(), unique("bad"), definition("endpoint", "\"" + endpoint + "\""))
              .andExpect(status().isBadRequest())
              .andExpect(jsonPath("$.code").value("ENDPOINT_REFUSED"))
              .andReturn();
      assertThat(Contract.violations(refused)).as(endpoint).isEmpty();
    }
    for (String endpoint :
        List.of("http://api.example.com/v1", "https://user:pw@api.example.com/", "https:/x")) {
      register(admin(), unique("bad"), definition("endpoint", "\"" + endpoint + "\""))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_SOURCE"));
    }
    register(
            admin(),
            unique("mqtt"),
            definition(
                "type",
                "\"MQTT\"",
                "dataset",
                "\"device-readings\"",
                "credentialPath",
                "\"etl/sources/broker\"",
                "options",
                "{\"mqtt.topic\":\"plant/+\"}",
                "schedule",
                "null",
                "endpoint",
                "\"mqtts://mqtt.internal:8883\""))
        .andExpect(status().isCreated());
  }

  @Test
  @Tag("API-002")
  @Tag("ERR-002")
  @Tag("INPUT-01")
  @Tag("INPUT-03")
  @Tag("INPUT-05")
  @Tag("INPUT-12")
  void refusesInvalidDefinitions() throws Exception {
    for (String body :
        List.of(
            "{}",
            "{\"name\":\"a\"",
            "{\"name\":\"a-b\",\"definition\":" + definition("owner", "null") + "}",
            "{\"name\":\"a-b\",\"definition\":" + definition("version", "7") + "}",
            "{\"name\":\"a-b\",\"definition\":" + definition("type", "\"FTP\"") + "}",
            "{\"name\":\"Upper Case\",\"definition\":" + definition() + "}",
            "{\"name\":\"a-b\",\"definition\":" + definition("dataset", "\"x_y\"") + "}",
            "{\"name\":\"a-b\",\"definition\":" + definition("schedule", "\"hourly\"") + "}",
            "{\"name\":\"a-b\",\"definition\":" + definition("credentialPath", "\"hunter2\"") + "}",
            "{\"name\":\"a-b\",\"definition\":"
                + definition("options", "{\"api-key\":\"hunter2\"}")
                + "}")) {
      MvcResult result =
          postJson(admin(), "/v1/sources", body)
              .andExpect(status().isBadRequest())
              .andExpect(jsonPath("$.code").exists())
              .andReturn();
      assertThat(Contract.responseViolations(result)).as(body).isEmpty();
      assertThat(result.getResponse().getContentAsString()).doesNotContain("hunter2");
    }
  }

  @Test
  @Tag("API-004")
  @Tag("ERR-001")
  @Tag("DB-005")
  @Tag("CONTRACT-007")
  void refusesTheSameNameTwice() throws Exception {
    String name = registered("orders");
    MvcResult taken =
        register(admin(), name, definition())
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("SOURCE_NAME_TAKEN"))
            .andReturn();
    assertThat(Contract.violations(taken)).isEmpty();
  }

  @Test
  @Tag("API-003")
  @Tag("API-005")
  void answersMissingSourcesAndMethods() throws Exception {
    MvcResult missing =
        getPath(reader(), "/v1/sources/" + unique("none"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"))
            .andReturn();
    assertThat(Contract.violations(missing)).isEmpty();
    perform(delete("/v1/sources/orders"), admin()).andExpect(status().isMethodNotAllowed());
  }

  @Test
  @Tag("API-008")
  @Tag("ABUSE-03")
  @Tag("DB-009")
  void listsPageByPage() throws Exception {
    String prefix = unique("paged");
    for (String suffix : List.of("-c", "-a", "-b")) {
      register(admin(), prefix + suffix, definition()).andExpect(status().isCreated());
    }
    List<String> names = new ArrayList<>();
    @Nullable String cursor = null;
    do {
      MvcResult page =
          getPath(reader(), "/v1/sources?limit=2" + (cursor == null ? "" : "&cursor=" + cursor))
              .andExpect(status().isOk())
              .andReturn();
      assertThat(Contract.violations(page)).isEmpty();
      body(page).get("items").forEach(item -> names.add(item.get("name").asString()));
      cursor = body(page).has("nextCursor") ? body(page).get("nextCursor").asString() : null;
    } while (cursor != null);

    assertThat(names).isSorted().doesNotHaveDuplicates();
    assertThat(names).containsSubsequence(prefix + "-a", prefix + "-b", prefix + "-c");
    getPath(reader(), "/v1/sources?limit=101").andExpect(status().isBadRequest());
    getPath(reader(), "/v1/sources?cursor=AAAA").andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("AC-005: disabling writes one event that the service cannot change")
  @Tag("AUDIT-04")
  void recordsDisablingOnce() throws Exception {
    String name = registered("orders");
    String person = unique("admin");
    change(issuer.token(person, "administrator"), name, 1, definition("enabled", "false"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.definition.enabled").value(false));

    MvcResult trail =
        getPath(admin(), "/v1/audit-events?limit=100").andExpect(status().isOk()).andReturn();
    assertThat(Contract.violations(trail)).isEmpty();
    List<JsonNode> disabled = new ArrayList<>();
    body(trail)
        .get("items")
        .forEach(item -> {
          if (item.get("target").asString().equals("source/" + name + "/2")) {
            disabled.add(item);
          }
        });
    assertThat(disabled).hasSize(1);
    assertThat(disabled.getFirst().get("action").asString()).isEqualTo("SOURCE_DISABLED");
    assertThat(disabled.getFirst().get("actor").asString()).isEqualTo(person);

    for (String statement :
        List.of(
            "update audit_event set actor_subject = 'x'",
            "delete from audit_event",
            "truncate audit_event",
            "update source_version set endpoint_uri = 'x'")) {
      assertThatThrownBy(
              () -> {
                try (Connection connection = database.asService();
                    Statement change = connection.createStatement()) {
                  change.execute(statement);
                }
              })
          .as(statement)
          .isInstanceOfSatisfying(
              SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("42501"));
    }
  }

  @Test
  void pagesThroughTheAuditTrail() throws Exception {
    registered("one");
    registered("two");
    MvcResult first = getPath(admin(), "/v1/audit-events?limit=1").andReturn();
    MvcResult second =
        getPath(
                admin(),
                "/v1/audit-events?limit=1&cursor=" + body(first).get("nextCursor").asString())
            .andExpect(status().isOk())
            .andReturn();
    assertThat(body(second).at("/items/0/id")).isNotEqualTo(body(first).at("/items/0/id"));
    getPath(admin(), "/v1/audit-events?cursor=AAAA").andExpect(status().isBadRequest());
  }

  @Test
  @Tag("INPUT-06")
  void treatsSqlAsText() throws Exception {
    String injection = "x'; drop table source; --";
    registered("orders", "owner", "\"" + injection + "\"");
    getPath(reader(), "/v1/sources?cursor=" + CursorCodec.encode("'; drop table source; --"))
        .andExpect(status().isOk());
    assertThat(
            database.count(
                "select count(*) from source_version where owner_contact = ?", injection))
        .isPositive();
  }

  @Test
  @Tag("CONTRACT-006")
  void keepsTheFieldsConsumersRead() throws Exception {
    String name = registered("orders");
    JsonNode source = body(getPath(reader(), "/v1/sources/" + name).andReturn());
    assertThat(source.propertyNames()).contains("name", "version", "definition");
    assertThat(source.get("definition").propertyNames())
        .contains("type", "endpoint", "dataset", "schedule", "owner", "classification", "enabled");
    JsonNode page = body(getPath(reader(), "/v1/sources?limit=1").andReturn());
    assertThat(page.get("items").get(0).propertyNames()).contains("name", "version");
  }
}
