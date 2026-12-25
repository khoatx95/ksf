package com.kbi.factory.adapter.out.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class GitHubAppKeyTest {

  /** Where the PKCS#1 key starts in the PKCS#8 form of a 2048-bit RSA key. */
  private static final int PKCS1_OFFSET = 26;

  private static final Instant NOW = Instant.parse("2026-12-25T12:00:00Z");

  @Test
  void signsTheSameTokenWithEitherFormOfTheKey() throws GeneralSecurityException {
    KeyPair pair = generated();
    byte[] pkcs8 = pair.getPrivate().getEncoded();
    String current = pem("PRIVATE KEY", pkcs8);
    // What GitHub hands out, here in one line as an environment variable may hold it.
    String downloaded =
        pem("RSA PRIVATE KEY", Arrays.copyOfRange(pkcs8, PKCS1_OFFSET, pkcs8.length))
            .replace("\n", "\\n");

    String token = GitHubAppKey.of("Iv1.abc", downloaded).token(NOW);

    assertThat(token).isEqualTo(GitHubAppKey.of("Iv1.abc", current).token(NOW));
    String[] parts = token.split("\\.", -1);
    assertThat(new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8))
        .isEqualTo(
            "{\"iat\":"
                + (NOW.getEpochSecond() - 60)
                + ",\"exp\":"
                + (NOW.getEpochSecond() + 480)
                + ",\"iss\":\"Iv1.abc\"}");
    Signature signature = Signature.getInstance("SHA256withRSA");
    signature.initVerify(pair.getPublic());
    signature.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
    assertThat(signature.verify(Base64.getUrlDecoder().decode(parts[2]))).isTrue();
  }

  @Test
  void refusesAnIdOrKeyItCannotUseWithoutQuotingIt() {
    assertThatIllegalArgumentException().isThrownBy(() -> GitHubAppKey.of("a\"b", "key"));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> GitHubAppKey.of("1", pem("PRIVATE KEY", new byte[] {1, 2, 3})))
        .withMessage("The GitHub App private key cannot be read");
  }

  private static String pem(String label, byte[] der) {
    String dashes = "-----";
    return dashes
        + "BEGIN "
        + label
        + dashes
        + "\n"
        + Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(der)
        + "\n"
        + dashes
        + "END "
        + label
        + dashes
        + "\n";
  }

  private static KeyPair generated() throws GeneralSecurityException {
    KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
    generator.initialize(2048);
    return generator.generateKeyPair();
  }
}
