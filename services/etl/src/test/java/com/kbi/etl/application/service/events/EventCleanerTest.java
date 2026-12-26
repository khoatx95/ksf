package com.kbi.etl.application.service.events;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.etl.adapter.out.contract.AsyncApiTopics;
import com.kbi.etl.adapter.out.json.JacksonEventFormats;
import com.kbi.etl.adapter.out.metrics.MicrometerStreamMetrics;
import com.kbi.etl.adapter.out.validation.JsonSchemaChecks;
import com.kbi.etl.application.model.command.ReceivedEvent;
import com.kbi.etl.application.model.result.CleanResult;
import com.kbi.etl.application.service.ports.StreamPorts;
import com.kbi.etl.domain.model.DatasetName;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class EventCleanerTest {

  private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");
  private static final DatasetName DEVICES = new DatasetName("devices");
  private static final DatasetName CUSTOMERS = new DatasetName("customers");
  private static final DatasetName READINGS = new DatasetName("device-readings");

  private final JsonMapper json = JsonMapper.builder().build();
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final EventCleaner cleaner =
      new EventCleaner(
          new StreamPorts(
              new AsyncApiTopics(new ClassPathResource("contract/asyncapi.yaml"), json),
              new JsonSchemaChecks(),
              new JacksonEventFormats(),
              new MicrometerStreamMetrics(registry)),
          new SchemaVersions(),
          Clock.fixed(NOW, ZoneOffset.UTC));
  private final Set<String> seen = new HashSet<>();

  private static ReceivedEvent event(
      DatasetName dataset, @Nullable String key, @Nullable String body, @Nullable String source) {
    return new ReceivedEvent(dataset, 1, 7, key, body, source, null, NOW.minusSeconds(1));
  }

  private CleanResult clean(ReceivedEvent event) {
    return cleaner.clean(
        event, (source, id) -> seen.add(source + id), (dataset, key) -> Optional.empty());
  }

  private static String device(String site) {
    return "{\"deviceId\":\"p\",\"site\":\"" + site + "\",\"model\":\"m\"}";
  }

  private static String reading(String more) {
    return "{\"id\":\"r\",\"deviceId\":\"p\",\"metric\":\"t\",\"value\":1e2,"
        + "\"occurredAt\":\"2026-12-26T09:30:00.5-05:00\""
        + more
        + "}";
  }

  private void refused(ReceivedEvent event, String code) {
    assertThat(clean(event))
        .isInstanceOfSatisfying(
            CleanResult.Refused.class, refused -> assertThat(refused.code()).isEqualTo(code));
  }

  private static String change(String operation, String before, String after) {
    return "{\"op\":\"%s\",\"before\":%s,\"after\":%s,\"source\":{\"ts_ms\":%d,\"lsn\":1}}"
        .formatted(operation, before, after, NOW.minusSeconds(4).toEpochMilli());
  }

  private JsonNode changed(String operation, String before, String after) {
    CleanResult result = clean(event(CUSTOMERS, "17", change(operation, before, after), "shop-db"));
    assertThat(result).isInstanceOf(CleanResult.Cleaned.class);
    return json.readTree(((CleanResult.Cleaned) result).event()).get("data");
  }

  @Test
  void tellsWhatHappenedToTheRow() {
    String row = "{\"customer_id\":17,\"name\":\"Ada\",\"city\":null}";
    JsonNode inserted = changed("c", "null", row);
    assertThat(inserted.get("operation").asString()).isEqualTo("INSERT");
    assertThat(inserted.get("changedAt").asString()).isEqualTo("2026-12-26T09:59:56Z");
    assertThat(inserted.get("row")).isEqualTo(json.readTree(row));
    assertThat(changed("r", "null", row).get("operation").asString()).isEqualTo("SNAPSHOT");

    // PostgreSQL knows the key of a deleted row and sends null for the rest, which is not known.
    JsonNode deleted = changed("d", "{\"customer_id\":17,\"name\":null}", "null");
    assertThat(deleted.get("operation").asString()).isEqualTo("DELETE");
    assertThat(deleted.get("row")).isEqualTo(json.readTree("{\"customer_id\":17}"));
    assertThat(registry.get("kbi.etl.cdc.lag").timer().mean(TimeUnit.SECONDS)).isEqualTo(4);
    assertThat(registry.get("kbi.etl.cdc.changes").tag("operation", "DELETE").counter().count())
        .isEqualTo(1);
  }

  @Test
  void leavesOutValuesThatWereNotSent() {
    JsonNode updated =
        changed("u", "null", "{\"customer_id\":17,\"name\":\"__debezium_unavailable_value\"}");
    assertThat(updated.get("row")).isEqualTo(json.readTree("{\"customer_id\":17}"));
  }

  @Test
  void refusesColumnsThatNobodyReviewed() {
    String row = "{\"customer_id\":17,\"national_id\":\"x\"}";
    refused(event(CUSTOMERS, "17", change("c", "null", row), "shop-db"), "SCHEMA_VIOLATED");
  }

  @Test
  void refusesWhatItCannotProcess() {
    refused(event(DEVICES, "p", null, "s"), "NOT_TEXT");
    refused(event(DEVICES, "p", device("x"), null), "NO_SOURCE");
    refused(event(DEVICES, null, device("x"), "s"), "NO_KEY");
    refused(event(DEVICES, "p", "[]", "s"), "NOT_JSON");
    refused(event(DEVICES, "p", device("x") + "{}", "s"), "NOT_JSON");
    refused(event(DEVICES, "p", device(""), "s"), "SCHEMA_VIOLATED");
    refused(
        event(READINGS, "p", reading(",\"note\":\"" + "x".repeat(2_000_000) + "\""), "s"),
        "TOO_LARGE");
    refused(event(new DatasetName("unknown"), "p", "{}", "s"), "PROCESSING_FAILED");
  }

  @Test
  void writesTimesInUtcAndNamesThePlaceWithoutId() {
    assertThat(clean(event(READINGS, "p", reading(",\"note\":{\"a\":[1.0]}"), "s")))
        .isInstanceOfSatisfying(
            CleanResult.Cleaned.class,
            cleaned -> {
              JsonNode clean = json.readTree(cleaned.event());
              assertThat(clean.get("id").asString()).isEqualTo("1-7");
              assertThat(clean.get("time").asString()).isEqualTo("2026-12-26T09:59:59Z");
              assertThat(clean.at("/data/occurredAt").asString())
                  .isEqualTo("2026-12-26T14:30:00.500Z");
              assertThat(cleaned.event()).contains("\"note\":{\"a\":[1.0]}");
              assertThat(clean.at("/data/device").isMissingNode()).isTrue();
            });
    assertThat(registry.get("kbi.etl.stream.reference-missing").counter().count()).isEqualTo(1);
    assertThat(registry.get("kbi.etl.stream.delay").timer().max(TimeUnit.SECONDS)).isEqualTo(1);
  }

  @Test
  void anInvalidEventDoesNotUseUpItsId() {
    ReceivedEvent invalid = new ReceivedEvent(DEVICES, 0, 1, "p", device(""), "s", "e-1", NOW);
    ReceivedEvent corrected = new ReceivedEvent(DEVICES, 0, 2, "p", device("x"), "s", "e-1", NOW);

    assertThat(clean(invalid)).isInstanceOf(CleanResult.Refused.class);
    assertThat(clean(corrected)).isInstanceOf(CleanResult.Cleaned.class);
    assertThat(clean(corrected)).isInstanceOf(CleanResult.Repeated.class);
  }
}
