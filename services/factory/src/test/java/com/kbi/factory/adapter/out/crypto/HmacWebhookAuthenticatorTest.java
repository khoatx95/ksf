package com.kbi.factory.adapter.out.crypto;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class HmacWebhookAuthenticatorTest {

  /** The example of GitHub's documentation for validating deliveries. */
  private static final byte[] BODY = "Hello, World!".getBytes(StandardCharsets.UTF_8);

  private static final String SIGNATURE =
      "sha256=757107ea0eb2509fc211221cce984b8a37570b6d7586c22c46f4379c8b043e17";

  private final HmacWebhookAuthenticator signature =
      new HmacWebhookAuthenticator("It's a Secret to Everybody");

  @Test
  void acceptsOnlyTheSignatureOfTheBody() {
    assertThat(signature.signs(BODY, SIGNATURE)).isTrue();
    assertThat(signature.signs("Hello, World?".getBytes(StandardCharsets.UTF_8), SIGNATURE))
        .isFalse();
    assertThat(signature.signs(BODY, SIGNATURE.substring(7))).isFalse();
    assertThat(signature.signs(BODY, "sha256=")).isFalse();
    assertThat(signature.signs(BODY, null)).isFalse();
  }
}
