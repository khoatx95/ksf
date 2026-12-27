package com.kbi.etl.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.support.ApiTest;
import com.kbi.etl.support.Contract;
import com.kbi.etl.support.KafkaBroker;
import com.kbi.etl.support.PublishedWarehouse;
import com.kbi.etl.support.RealmStub;
import com.kbi.etl.support.TokenIssuer;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

@TestPropertySource(
    properties = {
      "etl.features.data-api=true",
      "etl.features.dashboards-and-sharing=true",
      "etl.sharing.apply-interval=200ms"
    })
@DisplayName("PRD-026: shares of published data")
class ShareApiIT extends ApiTest {

  private static final PublishedWarehouse WAREHOUSE = PublishedWarehouse.shared();
  private static final RealmStub REALM = new RealmStub();
  private static final String RECIPIENT = "pretend-partner";
  private static final String SHARE = "/v1/shares/orders";

  @TempDir static Path shares;

  @Autowired private MeterRegistry meters;

  @DynamicPropertySource
  static void sharing(DynamicPropertyRegistry registry) throws IOException {
    KafkaBroker.shared().register(registry);
    WAREHOUSE.register(registry);
    REALM.register(registry);
    REALM.client(RECIPIENT, "profile", "dataset:order-totals");
    LocalDate today = LocalDate.now(ZoneOffset.UTC);
    write("orders", RECIPIENT, today.minusDays(1), today.plusDays(300));
    write("ended", RECIPIENT, today.minusDays(9), today.minusDays(1));
    registry.add("etl.sharing.files", () -> shares.toUri() + "*.yaml");
  }

  private static void write(String name, String recipient, LocalDate start, LocalDate end)
      throws IOException {
    Files.writeString(
        shares.resolve(name + ".yaml"),
        "recipient: "
            + recipient
            + "\ndatasets: [orders-by-day]\npurpose: Reports\nowner: '@me'\nstarts-on: "
            + start
            + "\nends-on: "
            + end
            + "\n");
  }

  @BeforeEach
  void renew() {
    PublishedWarehouse.publish(database);
    REALM.down(false);
    database.execute("update data_share set revoked_at = null");
    applied(Set.of("profile", "dataset:orders-by-day"));
  }

  private static void applied(Set<String> scopes) {
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> assertThat(REALM.scopes(RECIPIENT)).isEqualTo(scopes));
  }

  private String recipient() {
    return issuer.sign(
        TokenIssuer.claims("service-account-" + RECIPIENT)
            .claim("resource_access", null)
            .claim("azp", RECIPIENT)
            .claim("scope", "dataset:orders-by-day")
            .build());
  }

  private JsonNode checked(ResultActions result) throws Exception {
    MvcResult answer = result.andExpect(status().isOk()).andReturn();
    assertThat(Contract.violations(answer)).isEmpty();
    return body(answer);
  }

  @Test
  @DisplayName("FR-005: operators see the shares, with those that have ended")
  void listsShares() throws Exception {
    JsonNode first = checked(getPath(operator(), "/v1/shares?limit=1"));

    assertThat(first.get("items").get(0).get("name").asString()).isEqualTo("ended");
    assertThat(first.get("items").get(0).get("isActive").asBoolean()).isFalse();
    JsonNode second =
        checked(
            getPath(operator(), "/v1/shares?limit=1&cursor=" + first.get("nextCursor").asString()));
    assertThat(second.get("items").get(0).toString())
        .contains(
            "\"name\":\"orders\"",
            "\"recipient\":\"pretend-partner\"",
            "\"datasets\":[\"orders-by-day\"]",
            "\"isActive\":true")
        .doesNotContain("revokedAt");
    assertThat(second.has("nextCursor")).isFalse();
  }

  @Test
  @DisplayName("AC-005: what the recipient reads is logged and shown, the latest first")
  void logsAccess() throws Exception {
    database.execute("delete from data_access");
    getPath(recipient(), "/v1/datasets/orders-by-day/records?limit=7").andExpect(status().isOk());
    postJson(
            recipient(), "/v1/graphql", "{\"query\":\"{ordersByDay(limit:3){items{orderCount}}}\"}")
        .andExpect(status().isOk());
    getPath(recipient(), "/v1/datasets/order-totals/records").andExpect(status().isNotFound());
    database.execute(
        "insert into data_access select client_name, dataset_name, accessed_at - interval '1 hour',"
            + " 1, 5, now(), now(), 'etl', 'etl' from data_access limit 1");

    JsonNode latest = checked(getPath(operator(), SHARE + "/accesses?limit=1"));
    JsonNode earlier =
        checked(
            getPath(
                operator(),
                SHARE + "/accesses?limit=100&cursor=" + latest.get("nextCursor").asString()));

    long records =
        Stream.of(latest, earlier)
            .flatMap(page -> page.get("items").valueStream())
            .mapToLong(access -> access.get("recordCount").asLong())
            .sum();
    assertThat(records).isEqualTo(7 + 3 + 5);
    assertThat(latest.toString()).contains("\"dataset\":\"orders-by-day\"");
    assertThat(earlier.get("items").valueStream().toList().getLast().get("recordCount").asLong())
        .isEqualTo(5);
  }

  @Test
  @DisplayName("AC-005: a revoked share takes the scope away at once, and never comes back")
  void revokesShare() throws Exception {
    String administrator = admin();

    JsonNode revoked = checked(postJson(administrator, SHARE + "/revocations", ""));

    assertThat(REALM.scopes(RECIPIENT)).containsExactly("profile");
    assertThat(revoked.get("isActive").asBoolean()).isFalse();
    JsonNode again = checked(postJson(administrator, SHARE + "/revocations", ""));
    assertThat(again).isEqualTo(revoked);
    assertThat(
            database.count(
                "select count(*) from audit_event where action_name = 'SHARE_REVOKED'"
                    + " and target_resource = 'share/orders' and actor_subject = '"
                    + issuerSubject(administrator)
                    + "'"))
        .isEqualTo(1);
    assertThat(meters.get("kbi.etl.shares.revoked").gauge().value()).isEqualTo(1);
    assertThat(meters.get("kbi.etl.shares.active").gauge().value()).isZero();
  }

  private String issuerSubject(String token) {
    String payload =
        new String(
            Base64.getUrlDecoder().decode(token.split("\\.", -1)[1]), StandardCharsets.UTF_8);
    return json.readTree(payload).get("sub").asString();
  }

  @Test
  @DisplayName("NFR-002: a revocation that Keycloak did not hear is applied when it is back")
  void triesAgain() throws Exception {
    REALM.down(true);

    checked(postJson(admin(), SHARE + "/revocations", ""));

    assertThat(REALM.scopes(RECIPIENT)).contains("dataset:orders-by-day");
    await()
        .atMost(Duration.ofSeconds(10))
        .until(() -> meters.get("kbi.etl.shares.failed").gauge().value() == 1);
    REALM.down(false);
    applied(Set.of("profile"));
  }

  @Test
  @DisplayName("Only operators see shares, only administrators end them")
  void asksForRoles() throws Exception {
    getPath(reader(), "/v1/shares").andExpect(status().isForbidden());
    getPath(reader(), SHARE + "/accesses").andExpect(status().isForbidden());
    postJson(operator(), SHARE + "/revocations", "").andExpect(status().isForbidden());
    getPath(recipient(), "/v1/shares").andExpect(status().isForbidden());
    getPath(operator(), "/v1/shares/no-such-one/accesses").andExpect(status().isNotFound());
    postJson(admin(), "/v1/shares/no-such-one/revocations", "").andExpect(status().isNotFound());
    getPath(operator(), SHARE + "/accesses?cursor=eA").andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("FR-003: a live board keeps the contract, also without events")
  void showsEmptyBoard() throws Exception {
    JsonNode board = checked(getPath(reader(), "/v1/live-boards/orders"));

    assertThat(board.get("minutes").size()).isEqualTo(60);
    getPath(reader(), "/v1/live-boards/no-such-one").andExpect(status().isNotFound());
  }
}
