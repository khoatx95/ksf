package com.kbi.etl.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.etl.support.Contract;
import com.kbi.etl.support.EventTest;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/** The endpoints of the events against the contract (PRD-018). */
class EventApiIT extends EventTest {

  @Test
  @Tag("CONTRACT-001")
  void answersAsTheContractSays() throws Exception {
    String webhooks = sender("WEBHOOK", "orders");
    String clicks = sender("CLICKSTREAM", "web-clicks", "options", "{\"rate.per-minute\":\"1\"}");

    var stored = webhook(webhooks, SIGNING_KEY, Instant.now(), "m-1", order("o-1", "PAID"));
    assertThat(stored.andReturn().getResponse().getStatus()).isEqualTo(202);
    assertThat(Contract.violations(stored.andReturn())).isEmpty();
    var batch = batch(clicks, CLIENT_KEY, "[{\"id\":\"1\"}]");
    assertThat(batch.andReturn().getResponse().getStatus()).isEqualTo(202);
    assertThat(Contract.violations(batch.andReturn())).isEmpty();

    Map<Integer, ResultActions> refusals =
        Map.of(
            400, batch(sender("CLICKSTREAM", "web-clicks"), CLIENT_KEY, "[]"),
            401, batch(clicks, "guessed", "[{}]"),
            413, batch(clicks, CLIENT_KEY, "x".repeat(1024 * 1024 + 1)),
            429, batch(clicks, CLIENT_KEY, "[{\"id\":\"2\"}]"));
    for (var refusal : refusals.entrySet()) {
      MvcResult result = refusal.getValue().andReturn();
      assertThat(result.getResponse().getStatus()).isEqualTo(refusal.getKey());
      assertThat(Contract.responseViolations(result)).isEmpty();
    }
  }
}
