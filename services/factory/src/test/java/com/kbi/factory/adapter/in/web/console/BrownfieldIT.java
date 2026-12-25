package com.kbi.factory.adapter.in.web.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.application.model.command.CodeRequestCommand;
import com.kbi.factory.application.model.command.SubmitDesignCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.application.model.result.CodeOutcome;
import com.kbi.factory.application.model.result.SubmissionOutcome;
import com.kbi.factory.application.port.in.ReadProjectFilesUseCase;
import com.kbi.factory.domain.model.CodeChange;
import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.MigrationFile;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.SourceFile;
import com.kbi.factory.support.Submissions;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

/** Runs that change a product already in the repository (PRD-014), against the stand-in. */
@TestPropertySource(
    properties = {
      "factory.features.review=true",
      "factory.features.code-approval=true",
      "factory.features.publish=true",
      "factory.features.brownfield=true",
      "factory.publish.app-id=12345",
      "factory.publish.repositories=published-grown=acme/grown,published-conflict=acme/conflict,"
          + "published-moved=acme/moved,published-late=acme/late",
      "factory.runs.retry-delay=100ms",
      // The tests run the reminder work themselves.
      "factory.reminders.check-interval=1h",
      "factory.reminders.mail-interval=1h"
    })
class BrownfieldIT extends PublishedRunApiTest {

  private static final String V1 = "src/main/resources/db/migration/V1__create_order.sql";
  private static final String NOTE = "alter table customer_order add column note text;\n";

  /** The contract without the order's {@code id}, which it had on {@code main}. */
  private static final String RENAMED =
      Submissions.CONTRACT
          .replace("required: [id]", "required: [number]")
          .replace(
              "        id: {type: string, format: uuid}\n",
              "        number: {type: string, format: uuid}\n");

  @Autowired private ReadProjectFilesUseCase projectFiles;

  /**
   * FR-001, FR-004, AC-001 and AC-004: a second run changes what the first one published, shows
   * what it breaks, and takes no change of a migration that is there.
   */
  @Test
  void growsTheProductThatTheFirstRunPublished() throws Exception {
    github.create("acme/grown", Map.of("README.md", README));
    start("grown", "record Order() {}");
    until("COMPLETED");
    github.end("acme/grown", 1, true);
    final Map<String, String> published = github.files("acme/grown", "main");

    run = start(project);
    AgentTask design = claim(project, run);
    String spec =
        design.files().stream()
            .filter(path -> path.contains("/docs/spec/spec-"))
            .findFirst()
            .orElseThrow();
    assertThat(spec).startsWith("main/" + run + "/");
    assertThat(read(spec)).isEqualTo(published.get(spec.substring(spec.indexOf("docs/"))));
    int specVersion = submitSpec(project, design, answeredSpec());

    MigrationFile first = Submissions.migrations().get(0);
    SubmissionOutcome edited =
        submit(design, specVersion, new MigrationFile(first.name(), first.sql() + "-- changed\n"));
    assertThat(edited.toString()).contains("An existing migration must not change");
    SubmissionOutcome dropping =
        submit(
            design,
            specVersion,
            first,
            new MigrationFile("V2__drop.sql", "drop table customer_order;"));
    assertThat(dropping.toString()).contains("may only add");

    assertThat(submit(design, specVersion, first, new MigrationFile("V2__note.sql", NOTE)))
        .isInstanceOf(SubmissionOutcome.DesignStored.class);
    until("WAITING_FOR_APPROVAL");
    JsonNode review = review(developer, project, run);
    assertThat(review.get("againstMain").toString()).contains("id");

    approve(developer, authenticator, project, run).andExpect(status().isOk());
    until("WAITING_FOR_AGENT");
    AgentTask code = claim(project, run);
    assertThat(code.files())
        .contains(
            "scaffold/" + run + "/" + ORDER,
            "scaffold/" + run + "/" + V1,
            "scaffold/" + run + "/src/main/resources/db/migration/V2__note.sql");
    assertThat(read("scaffold/" + run + "/" + ORDER)).isEqualTo("record Order() {}");
    assertThat(read("scaffold/" + run + "/api/openapi.yaml")).contains("number:");

    submit(code, 0, code("record Order(String note) {}"));
    approveCode();
    until("COMPLETED");

    Map<String, String> second = github.files("acme/grown", publication().get("branch").asString());
    assertThat(second.get(ORDER)).isEqualTo("record Order(String note) {}");
    assertThat(second.get(V1)).isEqualTo(published.get(V1));
    assertThat(second).containsKeys("README.md", "src/main/resources/db/migration/V2__note.sql");
    assertThat(github.pulls("acme/grown")).hasSize(2);
  }

  /** FR-002 and AC-002: what both sides changed comes back to the agent between marks. */
  @Test
  void marksWhatConflictsWithMainForTheAgent() throws Exception {
    final double conflicted = counted("kbi.factory.returns.conflicted");
    github.create("acme/conflict", product());
    scaffolded("conflict");
    submit(claim(project, run), 0, code("record Order(int mine) {}"));
    approveCode();
    github.push("acme/conflict", "main", ORDER, "record Order(int theirs) {}\n");
    github.push("acme/conflict", "main", "NOTES.md", "By a person.\n");

    until("WAITING_FOR_AGENT");
    AgentTask returned = claim(project, run);

    assertThat(returned.rejection()).contains("Resolve the conflicts marked in: " + ORDER);
    assertThat(returned.codeVersion()).isEqualTo(2);
    String marked = read("code/2/" + ORDER);
    assertThat(marked)
        .contains("<<<<<<< main")
        .contains("record Order(int theirs) {}")
        .contains("record Order(int mine) {}");
    assertThat(counted("kbi.factory.returns.conflicted")).isEqualTo(conflicted + 1);
    CodeOutcome unresolved =
        submitCode.submitCode(
            agent(project),
            new CodeRequestCommand(
                returned.run().id(), returned.claim().claimId(), UUID.randomUUID(), 2),
            new CodeChange(List.of(), List.of(), null));
    assertThat(unresolved.toString()).contains("Resolve the conflict");

    submit(
        returned,
        2,
        new CodeChange(
            List.of(new SourceFile(ORDER, "record Order(int both) {}\n")), List.of(), null));
    approveCode();
    until("COMPLETED");

    Map<String, String> files =
        github.files("acme/conflict", publication().get("branch").asString());
    assertThat(files.get(ORDER)).isEqualTo("record Order(int both) {}\n");
    assertThat(files.get("NOTES.md")).isEqualTo("By a person.\n");
  }

  /** FR-003 and AC-003: a migration that reaches main after the design was approved. */
  @Test
  void pausesWhenMigrationReachesMainAfterApproval() throws Exception {
    github.create("acme/moved", product());
    approvedDesign("moved");
    github.push(
        "acme/moved",
        "main",
        "src/main/resources/db/migration/V2__other.sql",
        "create table other (id int);");

    until("PAUSED");

    assertThat(history()).contains("MAIN_CHANGED").contains("redo the design");
  }

  /** FR-003: a contract that changed while the code waited for its approval. */
  @Test
  void pausesInsteadOfPublishingWhenTheContractOnMainChanged() throws Exception {
    github.create("acme/late", product());
    scaffolded("late");
    submit(claim(project, run), 0, code("record Order() {}"));
    approveCode();
    github.push("acme/late", "main", "api/openapi.yaml", RENAMED);

    until("PAUSED");

    assertThat(history()).contains("MAIN_CHANGED");
    assertThat(github.pulls("acme/late")).isEmpty();
  }

  /** A repository as a run of the factory left it. */
  private Map<String, String> product() {
    Map<String, String> files = new LinkedHashMap<>();
    files.put("README.md", README);
    files.put("docs/spec/spec-1.json", json.writeValueAsString(answeredSpec()));
    files.put("api/openapi.yaml", Submissions.CONTRACT);
    files.put(V1, Submissions.MIGRATION);
    files.put(ORDER, "record Order() {}\n");
    return files;
  }

  /** A run of the project whose design was approved and not yet scaffolded. */
  private void approvedDesign(String repository) throws Exception {
    project = project("published-" + repository, false);
    run = waiting(project);
    register(developer, authenticator).andExpect(status().isCreated());
    approve(developer, authenticator, project, run).andExpect(status().isOk());
  }

  private void scaffolded(String repository) throws Exception {
    approvedDesign(repository);
    until("WAITING_FOR_AGENT");
  }

  private SubmissionOutcome submit(AgentTask task, int specVersion, MigrationFile... migrations) {
    return submitDesign.submitDesign(
        agent(project),
        new SubmitDesignCommand(
            task.run().id(),
            task.claim().claimId(),
            UUID.randomUUID(),
            specVersion,
            new DesignDocument(RENAMED, new ArrayList<>(List.of(migrations)))));
  }

  private String read(String path) {
    return projectFiles
        .read(new Caller(developer), new ProjectId(UUID.fromString(project)), path)
        .text();
  }
}
