package com.kbi.etl.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.application.port.out.SecretStore;
import com.kbi.etl.domain.model.SecretReference;
import com.kbi.etl.support.ApiTest;
import com.kbi.etl.support.Contract;
import com.kbi.etl.support.VaultServer;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.MvcResult;

/** Credentials stay in Vault (PRD-015 FR-004, NFR-003). */
@ExtendWith(OutputCaptureExtension.class)
class CredentialIT extends ApiTest {

  private static final String SECRET = "s3cr3t-" + UUID.randomUUID();

  @Autowired private SecretStore secrets;

  @Test
  @DisplayName("AC-003: a rotated secret is used and never shown, stored or logged")
  @Tag("ERR-005")
  @Tag("EXT-001")
  @Tag("EXT-002")
  @Tag("EXT-003")
  @Tag("EXT-004")
  @Tag("EXT-005")
  void usesTheRotatedCredentialWithoutShowingIt(CapturedOutput output) throws Exception {
    String path = "etl/sources/" + unique("rotated");
    VaultServer.shared().put(path, "key=" + SECRET);
    String name = registered("orders", "credentialPath", "\"" + path + "\"");
    MvcResult first =
        getPath(operator(), "/v1/sources/" + name + "/credential")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.version").value(1))
            .andReturn();
    assertThat(Contract.violations(first)).isEmpty();
    SecretReference reference = new SecretReference(path);
    assertThat(secrets.read(reference).field("key")).isEqualTo(SECRET);

    VaultServer.shared().put(path, "key=" + SECRET + "-2");
    await()
        .atMost(Duration.ofSeconds(10))
        .until(() -> secrets.read(reference).field("key").equals(SECRET + "-2"));

    MvcResult second = getPath(operator(), "/v1/sources/" + name + "/credential").andReturn();
    assertThat(body(second).get("version").asInt()).isEqualTo(2);
    MvcResult source = getPath(admin(), "/v1/sources/" + name).andReturn();
    assertThat(first.getResponse().getContentAsString()).doesNotContain(SECRET);
    assertThat(second.getResponse().getContentAsString()).doesNotContain(SECRET);
    assertThat(source.getResponse().getContentAsString()).doesNotContain(SECRET);
    assertThat(output.getAll()).doesNotContain(SECRET);
    assertThat(secrets.read(reference).toString()).doesNotContain(SECRET);
    assertThat(
            database.count(
                "select count(*) from source_version v where v::text like ?", "%" + SECRET + "%"))
        .isZero();
  }

  @Test
  void signsInAgainWhenItsTokenWasRevoked() {
    String path = "etl/sources/" + unique("revoked");
    VaultServer.shared().put(path, "key=one");
    secrets.read(new SecretReference(path));
    VaultServer.shared().revokeTokens();
    String other = "etl/sources/" + unique("revoked");
    VaultServer.shared().put(other, "key=two");
    assertThat(secrets.read(new SecretReference(other)).field("key")).isEqualTo("two");
  }

  @Test
  @Tag("EXT-006")
  void reportsMissingCredentials() throws Exception {
    String absent = registered("orders", "credentialPath", "\"etl/sources/absent\"");
    MvcResult missing =
        getPath(operator(), "/v1/sources/" + absent + "/credential")
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("CREDENTIAL_MISSING"))
            .andReturn();
    assertThat(Contract.violations(missing)).isEmpty();
    // Many missing credentials do not keep the others from being read.
    for (int i = 0; i < 10; i++) {
      getPath(operator(), "/v1/sources/" + absent + "/credential")
          .andExpect(jsonPath("$.code").value("CREDENTIAL_MISSING"));
    }
    getPath(operator(), "/v1/sources/" + registered("orders") + "/credential")
        .andExpect(status().isNotFound());
    getPath(reader(), "/v1/sources/" + absent + "/credential").andExpect(status().isForbidden());
  }
}
