package com.kbi.etl.adapter.in.streaming;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.support.StreamTest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

class DeadLetterApiIT extends StreamTest {

  private static final String LETTERS = "/v1/dead-letters/orders";

  private String source() throws Exception {
    return sender("WEBHOOK", "orders", "orderingKey", "\"orderId\"");
  }

  private long letter(String source, String id, String body) throws Exception {
    webhook(source, SIGNING_KEY, Instant.now(), id, body).andExpect(status().isAccepted());
    return dead("orders", source, 1).getLast().offset();
  }

  private ResultActions replay(String token, long offset, @Nullable String event) throws Exception {
    String more = event == null ? "" : ",\"event\":" + event;
    return postJson(
        token, LETTERS + "/replays", "{\"letters\":[{\"offset\":" + offset + more + "}]}");
  }

  @Test
  @Tag("CONTRACT-001")
  @DisplayName("PRD-019 AC-005: a corrected letter is replayed once, and the trail names by whom")
  void replaysCorrectedLettersOnce() throws Exception {
    String source = source();
    String broken = "{\"orderId\":\"o-9\",\"status\":\"BROKEN\"}";
    long offset = letter(source, "e-1", broken);
    String operator = unique("operator");
    String token = issuer.token(operator, "operator");
    getPath(token, LETTERS + "/" + offset)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.event").value(broken))
        .andExpect(jsonPath("$.letter.source").value(source))
        .andExpect(jsonPath("$.letter.eventId").value("e-1"))
        .andExpect(jsonPath("$.letter.code").value("SCHEMA_VIOLATED"))
        .andExpect(jsonPath("$.letter.replayedBy").doesNotExist());

    replay(token, offset, order("o-9", "PAID"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.outcomes[0].status").value("REPLAYED"));
    replay(token, offset, order("o-9", "PAID"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.outcomes[0].status").value("ALREADY_REPLAYED"));

    List<JsonNode> events = clean("orders", source, 1);
    assertThat(events).hasSize(1);
    assertThat(events.getFirst().get("id").asString()).isEqualTo("e-1");
    assertThat(events.getFirst().at("/data/status").asString()).isEqualTo("PAID");
    assertThat(kafka.records("etl.raw-orders.v1", source)).hasSize(2);
    getPath(token, LETTERS + "/" + offset)
        .andExpect(jsonPath("$.letter.replayedBy").value(operator));
    getPath(admin(), "/v1/audit-events?limit=1")
        .andExpect(jsonPath("$.items[0].actor").value(operator))
        .andExpect(jsonPath("$.items[0].action").value("DEAD_LETTER_CORRECTED"))
        .andExpect(jsonPath("$.items[0].target").value("dead-letters/orders/" + offset));
  }

  @Test
  void listsLettersNewestFirst() throws Exception {
    String source = source();
    long first = letter(source, "e-1", "{\"a\":1}");
    webhook(source, SIGNING_KEY, Instant.now(), "e-2", "{\"a\":2}");
    long second = dead("orders", source, 2).getLast().offset();
    String token = operator();

    String page =
        getPath(token, LETTERS + "?limit=1")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].offset").value(second))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String cursor = json.readTree(page).get("nextCursor").asString();
    getPath(token, LETTERS + "?limit=1&cursor=" + cursor)
        .andExpect(jsonPath("$.items[0].offset").value(first));
  }

  @Test
  void replaysUnchangedAndReportsWhatItCannot() throws Exception {
    String source = source();
    long offset = letter(source, "e-1", "{\"a\":1}");
    String token = operator();

    replay(token, offset, null).andExpect(jsonPath("$.outcomes[0].status").value("REPLAYED"));
    // The schema has not changed, so the same event is set aside again.
    assertThat(dead("orders", source, 2)).hasSize(2);
    replay(token, 999_999_999, null).andExpect(jsonPath("$.outcomes[0].status").value("NOT_FOUND"));
    kafka.send("etl.raw-orders.v1", "o-1", "{}", Instant.now(), Map.of("source", source + "-gone"));
    long gone = dead("orders", source + "-gone", 1).getFirst().offset();
    replay(token, gone, null).andExpect(jsonPath("$.outcomes[0].status").value("NOT_REPLAYABLE"));
  }

  @Test
  @Tag("AUTHZ-01")
  void lettersAreForOperators() throws Exception {
    getPath(reader(), LETTERS).andExpect(status().isForbidden());
    getPath(reader(), LETTERS + "/0").andExpect(status().isForbidden());
    replay(reader(), 0, null).andExpect(status().isForbidden());
    getPath(operator(), "/v1/dead-letters/unknown").andExpect(status().isNotFound());
    getPath(operator(), LETTERS + "/999999999").andExpect(status().isNotFound());
    getPath(operator(), LETTERS + "?cursor=eA")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    postJson(operator(), LETTERS + "/replays", "{\"letters\":[]}")
        .andExpect(status().isBadRequest());
  }
}
