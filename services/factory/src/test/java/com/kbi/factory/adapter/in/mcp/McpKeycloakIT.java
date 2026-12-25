package com.kbi.factory.adapter.in.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.factory.application.model.command.CreateProjectCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.AgentAccess;
import com.kbi.factory.application.port.in.CreateProjectUseCase;
import com.kbi.factory.application.port.in.GrantAgentAccessUseCase;
import com.kbi.factory.bootstrap.FactoryApplication;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.ProjectName;
import com.kbi.factory.support.Database;
import com.kbi.factory.support.KeycloakRealm;
import com.kbi.factory.support.McpClients;
import com.kbi.factory.support.ObjectStorage;
import io.modelcontextprotocol.modern.client.McpSyncClient;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;

/** Agent access against a real Keycloak with the realm the deployment imports (DEC-020). */
@SpringBootTest(
    classes = FactoryApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "factory.features.projects=true",
      "factory.features.runs=true",
      "factory.features.mcp=true",
      "factory.runs.worker=false",
      "factory.storage.purge-cron=-",
      "factory.mcp.public-url=https://factory.test"
    })
class McpKeycloakIT {

  private static final KeycloakRealm KEYCLOAK = KeycloakRealm.shared();
  private static final String PASSWORD = "correct-horse-battery";

  @LocalServerPort private int port;
  @Autowired private CreateProjectUseCase createProject;
  @Autowired private GrantAgentAccessUseCase grantAccess;

  private static String username = "";
  private static String subject = "";

  @DynamicPropertySource
  static void infrastructure(DynamicPropertyRegistry registry) {
    Database.shared().register(registry);
    ObjectStorage.shared().register(registry);
    KEYCLOAK.register(registry);
  }

  @BeforeAll
  static void createPerson() throws Exception {
    username = "person-" + UUID.randomUUID();
    subject = KEYCLOAK.createUser(username, PASSWORD);
  }

  private String project() {
    Project project =
        createProject.create(
            new Caller(subject),
            new CreateProjectCommand(new ProjectName("kc-" + UUID.randomUUID()), false));
    return project.id().value().toString();
  }

  private URI server(String project) {
    return URI.create("http://localhost:" + port + "/mcp/projects/" + project);
  }

  private AgentAccess grant(String project) {
    return grantAccess.grant(new Caller(subject), new ProjectId(UUID.fromString(project)));
  }

  @Test
  @Tag("AUTHN-001")
  @Tag("AUTHN-002")
  @Tag("AUTHN-005")
  @Tag("AUTHN-007")
  void givesThePreRegisteredClientTokenOfOneProjectThatItRenewsAndLoses() throws Exception {
    String project = project();
    AgentAccess access = grant(project);
    assertThat(access.clientId()).isEqualTo("factory-agent");
    assertThat(access.scope()).isEqualTo("project:" + project);
    assertThat(access.issuer()).isEqualTo(KEYCLOAK.issuer());
    // Asking again changes nothing.
    assertThat(grant(project)).isEqualTo(access);
    assertThat(KEYCLOAK.signInRefused(username, "wrong-password", access.scope())).isTrue();

    KeycloakRealm.Tokens tokens = KEYCLOAK.signIn(username, PASSWORD, access.scope());

    assertThat(tokens.consentPage()).contains("Project kc-");
    JsonNode claims = tokens.claims();
    assertThat(claims.get("sub").asString()).isEqualTo(subject);
    assertThat(claims.get("aud").toString()).contains("factory-mcp").doesNotContain("factory-api");
    assertThat(claims.get("scope").asString().split(" ")).contains("project:" + project);
    assertThat(claims.get("exp").asLong() - claims.get("iat").asLong()).isBetween(1L, 3600L);
    McpSyncClient agent = McpClients.client(server(project), tokens.accessToken());
    assertThat(agent.tools().list().tools()).hasSize(5);
    assertThat(McpClients.discover(server(project()), tokens.header()).statusCode()).isEqualTo(403);
    String forged = tokens.accessToken().substring(0, tokens.accessToken().length() - 4) + "AAAA";
    assertThat(
            McpClients.discover(server(project), Map.of("Authorization", "Bearer " + forged))
                .statusCode())
        .isEqualTo(401);

    KeycloakRealm.Tokens renewed = KEYCLOAK.refresh(tokens).orElseThrow();
    assertThat(McpClients.discover(server(project), renewed.header()).statusCode()).isEqualTo(200);
    KEYCLOAK.revoke(renewed);
    assertThat(KEYCLOAK.refresh(renewed)).isEmpty();
  }

  @Test
  @Tag("AUTHN-006")
  void refusesTokenWithoutProjectScope() throws Exception {
    String project = project();
    grant(project);

    KeycloakRealm.Tokens tokens = KEYCLOAK.signIn(username, PASSWORD, "");

    assertThat(McpClients.discover(server(project), tokens.header()).statusCode()).isEqualTo(401);
  }

  @Test
  void keepsTheRealmClosedToUnknownClientsAndGuessing() throws Exception {
    assertThat(KEYCLOAK.authorizeWithoutPkce()).contains("error=invalid_request");
    assertThat(KEYCLOAK.registerClientAnonymously()).isIn(List.of(401, 403));
    assertThat(KEYCLOAK.realm().get("bruteForceProtected").asBoolean()).isTrue();
    // Reminders of PRD-011 go to the address in the tokens of the console.
    assertThat(KEYCLOAK.defaultScopes("factory-console")).contains("email");
  }
}
