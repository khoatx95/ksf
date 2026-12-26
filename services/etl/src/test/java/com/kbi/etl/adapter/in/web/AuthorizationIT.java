package com.kbi.etl.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.support.ApiTest;
import com.kbi.etl.support.Contract;
import com.kbi.etl.support.TokenIssuer;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** What each role may do (PRD-015 FR-002). */
@ExtendWith(OutputCaptureExtension.class)
class AuthorizationIT extends ApiTest {

  @Autowired private RequestMappingHandlerMapping requestMappingHandlerMapping;

  @Test
  @DisplayName("AC-001: a reader who changes a source receives 403")
  @Tag("AUTHZ-002")
  @Tag("AUTHZ-01")
  @Tag("AUTHZ-02")
  @Tag("AUDIT-02")
  void readersAndOperatorsChangeNothing(CapturedOutput output) throws Exception {
    String name = registered("orders");
    for (String token : List.of(reader(), operator())) {
      MvcResult refused =
          change(token, name, 1, definition("enabled", "false"))
              .andExpect(status().isForbidden())
              .andExpect(jsonPath("$.code").value("OPERATION_NOT_PERMITTED"))
              .andReturn();
      assertThat(Contract.violations(refused)).isEmpty();
      register(token, unique("own"), definition()).andExpect(status().isForbidden());
      getPath(token, "/v1/audit-events").andExpect(status().isForbidden());
    }
    getPath(reader(), "/v1/sources/" + name).andExpect(jsonPath("$.version").value(1));
    assertThat(output.getAll()).contains("authorization_denied");
  }

  @Test
  @Tag("AUTHZ-001")
  @Tag("AUTHZ-07")
  @Tag("AUTHZ-04")
  void administratorsDoEverything() throws Exception {
    String name = registered("orders");
    getPath(admin(), "/v1/sources/" + name).andExpect(status().isOk());
    getPath(admin(), "/v1/audit-events").andExpect(status().isOk());
  }

  @Test
  @Tag("AUTHZ-005")
  @Tag("AUTHZ-06")
  void rolesCountOnlyWhenGrantedForThisService() throws Exception {
    String subject = unique("climber");
    for (var claims :
        List.of(
            TokenIssuer.claims(subject).claim("resource_access", null),
            TokenIssuer.claims(subject)
                .claim("resource_access", Map.of("other", Map.of("roles", List.of("reader")))),
            TokenIssuer.claims(subject)
                .claim("resource_access", null)
                .claim("roles", List.of("administrator"))
                .claim("scope", "administrator"))) {
      getPath(issuer.sign(claims.build()), "/v1/sources").andExpect(status().isForbidden());
    }
    register(issuer.token(subject, "ADMIN", "root"), unique("own"), definition())
        .andExpect(status().isForbidden());
  }

  @Test
  @Tag("AUTHZ-08")
  @Tag("ARCH-SEC-07")
  @Tag("CONFIG-07")
  void everyEndpointNeedsToken() throws Exception {
    for (RequestMappingInfo info : requestMappingHandlerMapping.getHandlerMethods().keySet()) {
      for (String path : info.getPatternValues()) {
        for (RequestMethod method : info.getMethodsCondition().getMethods()) {
          mvc.perform(request(HttpMethod.valueOf(method.name()), path.replaceAll("\\{\\w+}", "1")))
              .andExpect(status().isUnauthorized());
        }
      }
    }
    mvc.perform(get("/anything/else")).andExpect(status().isUnauthorized());
  }

  @Test
  @Tag("AUTHZ-006")
  @Tag("CONFIG-01")
  @Tag("CONFIG-08")
  @Tag("CONFIG-02")
  void onlyHealthIsPublic() throws Exception {
    mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    for (String path :
        List.of("/actuator/env", "/actuator/metrics", "/v3/api-docs", "/swagger-ui.html")) {
      mvc.perform(get(path)).andExpect(status().isUnauthorized());
      getPath(admin(), path).andExpect(status().isNotFound());
    }
  }

  @Test
  @Tag("CONFIG-04")
  @Tag("CONFIG-09")
  @Tag("CONFIG-03")
  void keepsNoSessionAndTrustsNoCookieOrOrigin() throws Exception {
    MvcResult read = getPath(reader(), "/v1/sources").andReturn();
    assertThat(read.getRequest().getSession(false)).isNull();
    assertThat(read.getResponse().getHeader("Set-Cookie")).isNull();
    mvc.perform(
            post("/v1/sources")
                .cookie(new Cookie("token", admin()))
                .contentType("application/json"))
        .andExpect(status().isForbidden());
    MvcResult cross =
        perform(get("/v1/sources").header("Origin", "https://evil.test"), reader()).andReturn();
    assertThat(cross.getResponse().getHeader("Access-Control-Allow-Origin")).isNull();
  }
}
