package com.kbi.etl.adapter.in.streaming;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.support.ConnectWorker;
import com.kbi.etl.support.KinesisEmulator;
import com.kbi.etl.support.PartnerKafka;
import com.kbi.etl.support.ShopDatabase;
import com.kbi.etl.support.StreamTest;
import com.kbi.etl.support.StubSource;
import com.kbi.etl.support.VaultServer;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

/** PRD-020 from the systems of others to the clean topics, over TLS and with real connectors. */
@TestPropertySource(
    properties = {"etl.features.change-capture=true", "etl.change-capture.check-interval=1s"})
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ChangeCaptureIT extends StreamTest {

  private static final String CLEAN = "etl.clean-customers.v1";
  private static final String SHOP = "shop-db";

  private static final ShopDatabase shop = new ShopDatabase();

  @TempDir static Path certificates;

  @Autowired private MeterRegistry registry;

  @DynamicPropertySource
  static void capture(DynamicPropertyRegistry registry) throws IOException {
    Path authorities = Files.writeString(certificates.resolve("ca.pem"), StubSource.certificate());
    registry.add("etl.change-capture.connect-url", ConnectWorker.shared()::url);
    registry.add("etl.change-capture.ca-file", authorities::toString);
  }

  @AfterAll
  static void stop() {
    shop.close();
  }

  private void source(String name, String type, String endpoint, String dataset, String options)
      throws Exception {
    register(
            admin(),
            name,
            definition(
                "type", "\"" + type + "\"",
                "endpoint", "\"" + endpoint + "\"",
                "schedule", "null",
                "orderingKey", "null",
                "dataset", "\"" + dataset + "\"",
                "options", options,
                "credentialPath", "\"etl/captures/" + name + "\""))
        .andExpect(status().isCreated());
  }

  private List<String> changes(int id) {
    return kafka.records(CLEAN, SHOP).stream()
        .map(message -> json.readTree(message.value()).get("data"))
        .filter(data -> data.at("/row/customer_id").asInt() == id)
        .map(data -> data.get("operation").asString())
        .toList();
  }

  private double gauge(String name) {
    return registry.get(name).tag("source.name", SHOP).gauge().value();
  }

  /** Runs statements and waits until the rows have so many changes, for at most ten seconds. */
  private void changed(String statements, int id, String... operations) {
    shop.execute(statements);
    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() -> assertThat(changes(id)).containsExactly(operations));
  }

  @Test
  @Order(1)
  @DisplayName("PRD-020 FR-005: a user that may do more than read the listed tables is refused")
  void refusesTooManyRights() throws Exception {
    VaultServer.shared()
        .put(
            "etl/captures/shop-db",
            "username=" + ShopDatabase.READER,
            "password=" + ShopDatabase.READER_PASSWORD);
    shop.execute("grant select on salaries to etl_reader");
    source(SHOP, "POSTGRESQL", shop.endpoint(), "customers", "{}");
    await()
        .atMost(Duration.ofSeconds(30))
        .ignoreExceptions()
        .untilAsserted(() -> assertThat(gauge("kbi.etl.cdc.down")).isEqualTo(1));
    assertThat(kafka.records("etl.raw-customers.v1", SHOP)).isEmpty();
    shop.execute("revoke select on salaries from etl_reader");
    await()
        .atMost(Duration.ofSeconds(60))
        .untilAsserted(() -> assertThat(gauge("kbi.etl.cdc.down")).isZero());
  }

  @Test
  @Order(2)
  @Tag("MSG-001")
  @DisplayName("PRD-020 AC-001, FR-002: changes are clean in order, each within ten seconds")
  void capturesChangesInOrder() {
    await()
        .atMost(Duration.ofSeconds(60))
        .untilAsserted(() -> {
          assertThat(changes(1)).containsExactly("SNAPSHOT");
          assertThat(changes(2)).containsExactly("SNAPSHOT");
        });
    changed(
        "insert into customers (customer_id, name, email, national_id, city)"
            + " values (3, 'Cleo', 'cleo@example.com', 'ID-3', 'Hue')",
        3,
        "INSERT");
    changed("update customers set city = 'Hanoi' where customer_id = 3", 3, "INSERT", "UPDATE");
    changed("delete from customers where customer_id = 3", 3, "INSERT", "UPDATE", "DELETE");

    JsonNode deleted =
        clean("customers", SHOP, 1).stream()
            .map(event -> event.get("data"))
            .filter(data -> data.get("operation").asString().equals("DELETE"))
            .findFirst()
            .orElseThrow()
            .get("row");
    assertThat(deleted.propertyNames()).containsExactly("customer_id");
  }

  @Test
  @Order(3)
  @DisplayName("PRD-020 AC-003: a restricted column is not in Kafka, and the user reads no more")
  void keepsRestrictedColumnsOut() {
    for (String topic : kafka.topics()) {
      for (var message : kafka.records(topic)) {
        assertThat(message.value() + message.key())
            .doesNotContain("ID-1", "ID-2", "ID-3", "ada@example.com", "cleo@example.com")
            .doesNotContain(ShopDatabase.READER_PASSWORD);
      }
    }
    JsonNode row =
        clean("customers", SHOP, 1).stream()
            .map(event -> event.at("/data/row"))
            .filter(data -> data.path("name").asString("").equals("Ada"))
            .findFirst()
            .orElseThrow();
    assertThat(row.get("email").asString()).isEqualTo("***");
    assertThat(row.has("national_id")).isFalse();
    assertThatThrownBy(() -> shop.executeAsReader("select * from salaries"))
        .hasMessageContaining("permission denied");
    assertThatThrownBy(() -> shop.executeAsReader("select national_id from customers"))
        .hasMessageContaining("permission denied");
  }

  @Test
  @Order(4)
  @Tag("MSG-002")
  @DisplayName("PRD-020 AC-002, NFR-003: changes made while the connector is down all arrive once")
  void losesNothingWhenItIsDown() {
    ConnectWorker.shared().kill();
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() -> assertThat(gauge("kbi.etl.cdc.down")).isEqualTo(1));
    double before = gauge("kbi.etl.cdc.slot-retained");
    for (int i = 0; i < 1000; i++) {
      shop.execute(
          "insert into customers (customer_id, name, city) values (" + (1000 + i) + ", 'x', 'y')");
    }
    // NFR-002: it is measured although nothing answers for the connector.
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(
            () -> assertThat(gauge("kbi.etl.cdc.slot-retained")).isGreaterThan(before + 100_000));
    ConnectWorker.shared().start();

    await()
        .atMost(Duration.ofMinutes(2))
        .untilAsserted(() -> assertThat(late()).hasSizeGreaterThanOrEqualTo(1000));
    assertThat(late()).hasSize(1000).doesNotHaveDuplicates();
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() -> assertThat(gauge("kbi.etl.cdc.down")).isZero());
  }

  private List<Integer> late() {
    return kafka.records(CLEAN, SHOP).stream()
        .map(message -> json.readTree(message.value()).at("/data/row/customer_id").asInt())
        .filter(id -> id >= 1000)
        .toList();
  }

  @Test
  @Order(5)
  @DisplayName("PRD-020 AC-005: a listed topic of a partner is mirrored, another one is not")
  void mirrorsListedTopics() throws Exception {
    try (PartnerKafka partner = new PartnerKafka()) {
      partner.create("acme.shipments", "acme.prices");
      String shipment =
          "{\"shipmentId\":\"s-%d\",\"orderId\":\"o-1\",\"state\":\"%s\","
              + "\"occurredAt\":\"2026-12-26T09:30:00Z\"}";
      partner.send("acme.shipments", "s-1", shipment.formatted(1, "DELIVERED"), Map.of());
      partner.send(
          "acme.shipments", "s-2", shipment.formatted(2, "LOST"), Map.of("source", "shop-db"));
      partner.send("acme.prices", "p-1", "{\"secret-price\":1}", Map.of());
      VaultServer.shared()
          .put(
              "etl/captures/acme",
              "username=" + PartnerKafka.USER,
              "password=" + PartnerKafka.PASSWORD);
      source("acme", "PARTNER_KAFKA", partner.endpoint(), "shipments", "{}");

      assertThat(clean("shipments", "acme", 1))
          .singleElement()
          .satisfies(event -> assertThat(event.at("/data/shipmentId").asString()).isEqualTo("s-1"));
      // Checked like every raw event, and its sender cannot claim to be someone else.
      assertThat(dead("shipments", "acme", 1)).hasSize(1);
      for (String topic : kafka.topics()) {
        assertThat(topic).doesNotContain("prices");
        assertThat(kafka.records(topic))
            .noneMatch(message -> String.valueOf(message.value()).contains("secret-price"));
      }
      disable("acme");
    }
  }

  @Test
  @Order(6)
  @DisplayName("PRD-020 FR-006: a Kinesis stream of a partner is mirrored")
  void mirrorsStreams() throws Exception {
    try (KinesisEmulator partner = new KinesisEmulator()) {
      partner.create("ticks");
      String tick = "{\"symbol\":\"%s\",\"price\":12.50,\"occurredAt\":\"2026-12-26T09:30:00Z\"}";
      partner.put("ticks", "KBI", tick.formatted("KBI"));
      partner.put("ticks", "ABC", tick.formatted("ABC"));
      VaultServer.shared().put("etl/captures/market", "access_key=test", "secret_key=test");
      source(
          "market", "KINESIS", partner.endpoint(), "market-ticks", "{\"region\":\"eu-central-1\"}");

      assertThat(clean("market-ticks", "market", 2))
          .extracting(event -> event.get("subject").asString())
          .containsExactlyInAnyOrder("KBI", "ABC");
      disable("market");
    }
  }

  private void disable(String name) throws Exception {
    JsonNode source =
        body(getPath(admin(), "/v1/sources/" + name).andExpect(status().isOk()).andReturn());
    String definition = source.get("definition").toString().replace("true", "false");
    change(admin(), name, source.get("version").asInt(), definition).andExpect(status().isOk());
  }
}
