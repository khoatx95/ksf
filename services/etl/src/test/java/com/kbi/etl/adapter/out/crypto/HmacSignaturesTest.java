package com.kbi.etl.adapter.out.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.kbi.etl.domain.model.WebhookSignature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class HmacSignaturesTest {

  private static final String KEY = "MfKQ9r8GKYqrTwjUPD8ILPZIo2LaLaSw";
  private static final String BODY = "{\"test\": 2432232314}";

  @Test
  @DisplayName("PRD-018 FR-001: the example of the Standard Webhooks specification is signed alike")
  void signsTheExampleOfTheSpecification() {
    WebhookSignature example =
        new WebhookSignature("msg_p5jXN8AQM9LWM0D4loKWxJek", "1614265330", "");
    HmacSignatures signatures = new HmacSignatures();

    assertThat(signatures.sign(example.signedText(BODY), "whsec_" + KEY))
        .isEqualTo("g0hM9SsE+OTPJTGt/tmIKtSyZlE3uFJELVlNIOLJ1OE=")
        .isEqualTo(signatures.sign(example.signedText(BODY), KEY))
        .isNotEqualTo(signatures.sign(example.signedText(BODY + " "), KEY));
  }

  @Test
  void refusesKeysThatAreNoBase64() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new HmacSignatures().sign("text", "not base64!"));
  }
}
