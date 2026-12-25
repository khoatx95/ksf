package com.kbi.factory.adapter.in.web.console;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.domain.model.CodeChange;
import com.kbi.factory.domain.model.SourceFile;
import com.kbi.factory.support.GitHubStandIn;
import com.kbi.factory.support.SmtpStandIn;
import com.kbi.factory.support.SoftwareAuthenticator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/** Takes runs through to publishing, against the stand-in for GitHub. */
abstract class PublishedRunApiTest extends SandboxApiTest {

  protected static final String README = "# Made by GitHub\n";
  protected static final String RUN = "/v1/projects/{p}/runs/{r}/";
  private static final String TEST = "src/test/java/app/domain/OrderTest.java";
  private static final String TESTS =
      """
      class OrderTest {
        @Test
        @Tag("%s")
        void rejectsZero() {}
      }
      """
          .formatted("BR-001");

  protected final GitHubStandIn github = GitHubStandIn.shared();
  protected final SoftwareAuthenticator authenticator = new SoftwareAuthenticator(ORIGIN);

  private String next = "";

  @DynamicPropertySource
  static void gitHub(DynamicPropertyRegistry registry) {
    registry.add("factory.publish.api-url", () -> GitHubStandIn.shared().url());
    registry.add("factory.publish.private-key", () -> GitHubStandIn.shared().privateKey());
    // Code approval sends reminders by mail.
    registry.add("spring.mail.host", () -> "127.0.0.1");
    registry.add("spring.mail.port", () -> SmtpStandIn.shared().port());
  }

  @Override
  protected String newProject() throws Exception {
    return next.isEmpty() ? super.newProject() : project(next, false);
  }

  /**
   * Takes a run of the project {@code published-<repository>} to the approval of its code; without
   * a repository, of a project that has none.
   */
  protected Map<String, String> start(String repository, String order) throws Exception {
    next = repository.isEmpty() ? "" : "published-" + repository;
    AgentTask task = held();
    register(developer, authenticator).andExpect(status().isCreated());
    submit(task, 0, code(order));
    return approveCode();
  }

  /** Has the sandbox pass the build and a person approve it; returns the files that were built. */
  protected Map<String, String> approveCode() throws Exception {
    JsonNode build = claimed();
    Map<String, String> files = new LinkedHashMap<>();
    build
        .get("files")
        .forEach(file -> files.put(file.get("path").asString(), file.get("text").asString()));
    send(
        build,
        Map.of(
            "outcome",
            "PASSED",
            "errors",
            List.of(),
            "missingLibraries",
            List.of(),
            "log",
            "log",
            "review",
            Map.of(
                "findings",
                List.of(),
                "rules",
                List.of(Map.of("rule", "BR-001", "covered", 2, "detected", 2)))));
    until("WAITING_FOR_APPROVAL");
    String digest =
        body(perform(get(RUN + "code-review", project, run), issuer.token(developer)).andReturn())
            .get("treeDigest")
            .asString();
    approve(
            developer,
            project,
            run,
            signed(developer, authenticator, project, run, "APPROVE", digest))
        .andExpect(status().isOk());
    return files;
  }

  protected ResultActions act(String action) throws Exception {
    return perform(post(RUN + action, project, run), console(developer));
  }

  protected JsonNode publication() throws Exception {
    return body(
        perform(get(RUN + "publication", project, run), issuer.token(developer))
            .andExpect(status().isOk())
            .andReturn());
  }

  protected String history() throws Exception {
    return perform(get(RUN + "history", project, run), issuer.token(developer))
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  protected static CodeChange code(String order) {
    return new CodeChange(
        List.of(new SourceFile(ORDER, order), new SourceFile(TEST, TESTS)), List.of(), null);
  }
}
