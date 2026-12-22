package com.kbi.factory.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.support.ApiTest;
import com.kbi.factory.support.Contract;
import com.kbi.factory.support.TokenIssuer;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jwt.PlainJWT;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/** Which access tokens authenticate a request (PRD-001 FR-001), with real signed tokens. */
@ExtendWith(OutputCaptureExtension.class)
class AuthenticationIT extends ApiTest {

  private ResultActions list(String token) throws Exception {
    return perform(get("/v1/projects"), token);
  }

  private void refused(String token) throws Exception {
    list(token)
        .andExpect(status().isUnauthorized())
        .andExpect(header().string("WWW-Authenticate", "Bearer"))
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  @Tag("AUTHN-001")
  @Tag("AUTHN-09")
  void acceptsValidToken() throws Exception {
    list(issuer.token(unique("person"))).andExpect(status().isOk());
  }

  @Test
  @Tag("AUTHN-003")
  @Tag("AUTHN-01")
  void refusesRequestWithoutToken() throws Exception {
    MvcResult result =
        mvc.perform(get("/v1/projects")).andExpect(status().isUnauthorized()).andReturn();
    assertThat(Contract.responseViolations(result)).isEmpty();
  }

  @Test
  @Tag("AUTHN-002")
  void refusesCredentialsThatAreNoToken() throws Exception {
    refused("not-a-token");
    mvc.perform(get("/v1/projects").header("Authorization", "Basic YWRtaW46YWRtaW4="))
        .andExpect(status().isUnauthorized());
  }

  @Test
  @Tag("AUTHN-004")
  @Tag("AUTHN-03")
  void refusesAnExpiredToken() throws Exception {
    Instant past = Instant.now().minusSeconds(600);
    refused(
        issuer.sign(TokenIssuer.claims(unique("person")).expirationTime(Date.from(past)).build()));
    refused(issuer.sign(TokenIssuer.claims(unique("person")).expirationTime(null).build()));
  }

  @Test
  @Tag("AUTHN-005")
  @Tag("AUTHN-02")
  void refusesTokenSignedByAnotherKey() throws Exception {
    refused(
        issuer.sign(
            TokenIssuer.claims(unique("person")).build(),
            TokenIssuer.newKey("test-key"),
            JWSAlgorithm.RS256));
  }

  @Test
  @Tag("AUTHN-006")
  @Tag("AUTHN-04")
  void refusesAnotherIssuer() throws Exception {
    refused(
        issuer.sign(TokenIssuer.claims(unique("person")).issuer("https://attacker.test/").build()));
  }

  @Test
  @Tag("AUTHN-006")
  @Tag("AUTHN-05")
  void refusesAnotherAudience() throws Exception {
    refused(issuer.sign(TokenIssuer.claims(unique("person")).audience("other-api").build()));
  }

  @Test
  @Tag("AUTHN-06")
  void refusesOtherAlgorithms() throws Exception {
    var claims = TokenIssuer.claims(unique("person")).build();
    refused(issuer.sign(claims, issuer.key(), JWSAlgorithm.RS512));
    refused(TokenIssuer.signedWithSecret(claims));
    refused(new PlainJWT(claims).serialize());
  }

  @Test
  @Tag("AUTHN-07")
  void refusesRefreshToken() throws Exception {
    // As Keycloak issues them: signed with a secret of the provider, addressed to the provider.
    refused(
        TokenIssuer.signedWithSecret(
            TokenIssuer.claims(unique("person"))
                .audience(TokenIssuer.ISSUER)
                .claim("typ", "Refresh")
                .build()));
  }

  @Test
  void refusesTokenWithoutUsableSubject() throws Exception {
    refused(issuer.sign(TokenIssuer.claims(unique("person")).subject(null).build()));
    refused(issuer.sign(TokenIssuer.claims("s".repeat(256)).build()));
  }

  @Test
  @Tag("DATA-02")
  @Tag("OBS-007")
  @Tag("AUDIT-01")
  @Tag("AUDIT-05")
  void recordsFailedAuthenticationWithoutTheToken(CapturedOutput output) throws Exception {
    String expired =
        issuer.sign(
            TokenIssuer.claims(unique("person"))
                .expirationTime(Date.from(Instant.now().minusSeconds(600)))
                .build());
    String valid = issuer.token(unique("person"));
    refused(expired);
    list(valid).andExpect(status().isOk());

    assertThat(output.getAll())
        .contains("authentication_failed", "/v1/projects")
        .doesNotContain(expired, valid);
  }
}
