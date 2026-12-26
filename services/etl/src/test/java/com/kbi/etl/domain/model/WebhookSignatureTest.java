package com.kbi.etl.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class WebhookSignatureTest {

  private static final Instant SENT = Instant.ofEpochSecond(1614265330);

  private static WebhookSignature sent(String id, String time, String signatures) {
    return new WebhookSignature(id, time, signatures);
  }

  @Test
  void findsTheExpectedSignatureAmongSeveral() {
    // Several while the sender replaces its key.
    assertThat(sent("m", "1614265330", "v1,AAAA v1a,BBBB v1,CCCC").contains("CCCC")).isTrue();
    assertThat(sent("m", "1614265330", "v1,AAAA v1a,BBBB").contains("BBBB")).isFalse();
    assertThat(sent("m", "1614265330", "").contains("AAAA")).isFalse();
  }

  @Test
  @DisplayName("PRD-018 FR-001: a signature is valid for 5 minutes in both directions")
  void refusesOldAndEarlySignatures() {
    WebhookSignature signature = sent("m", "1614265330", "v1,AAAA");
    Duration limit = Duration.ofMinutes(5);
    assertThat(signature.isCurrent(SENT.plus(limit))).isTrue();
    assertThat(signature.isCurrent(SENT.minus(limit))).isTrue();
    assertThat(signature.isCurrent(SENT.plus(limit).plusMillis(1))).isFalse();
    assertThat(signature.isCurrent(SENT.minus(limit).minusMillis(1))).isFalse();
  }

  @Test
  void refusesValuesThatAreNoIdOrTime() {
    for (String time : List.of("", "x", "-1", "1614265330.5", "999999999999")) {
      assertThat(sent("m", time, "v1,AAAA").isCurrent(SENT)).as(time).isFalse();
    }
    assertThat(sent("m".repeat(257), "1614265330", "v1,AAAA").isCurrent(SENT)).isFalse();
    assertThat(sent("", "1614265330", "v1,AAAA").isCurrent(SENT)).isFalse();
    assertThat(sent("m", "1614265330", "v1,A".repeat(501)).isCurrent(SENT)).isFalse();
  }
}
