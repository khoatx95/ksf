package com.kbi.factory.adapter.in.web;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.support.ApiTest;
import com.kbi.factory.support.Concurrently;
import com.kbi.factory.support.Contract;
import io.micrometer.core.instrument.MeterRegistry;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/** The input API against the real database, with real tokens (PRD-002 AC-001, AC-003). */
class InputApiIT extends ApiTest {

  private static final MediaType MARKDOWN = MediaType.parseMediaType("text/markdown;charset=UTF-8");
  private static final int MIB = 1 << 20;

  @Autowired private MeterRegistry meters;

  /** A project with a developer of its own. */
  private Team team() throws Exception {
    String admin = unique("admin");
    String developer = unique("dev");
    String id = createProject(admin);
    putMembers(issuer.token(admin), id, members(0, admin, developer)).andExpect(status().isOk());
    return new Team(id, admin, developer);
  }

  private record Team(String project, String admin, String developer) {}

  private ResultActions submit(String subject, String project, byte[] body) throws Exception {
    return perform(
        post("/v1/projects/{id}/inputs", project).contentType(MARKDOWN).content(body),
        issuer.token(subject));
  }

  private ResultActions submit(Team team, String text) throws Exception {
    return submit(team.developer(), team.project(), text.getBytes(UTF_8));
  }

  private ResultActions list(String subject, String project, String query) throws Exception {
    return perform(get("/v1/projects/" + project + "/inputs" + query), issuer.token(subject));
  }

  private ResultActions read(String subject, String project, int version) throws Exception {
    return perform(
        get("/v1/projects/{id}/inputs/{version}", project, version), issuer.token(subject));
  }

  private long versions(String project) {
    return database.count("select count(*) from input_version where project_id = ?::uuid", project);
  }

  @Test
  @Tag("API-001")
  @Tag("API-007")
  void storesEachSubmissionAsVersionReadableByteForByte() throws Exception {
    Team team = team();
    byte[] first =
        "# Input\r\n\tZahlungen – 支払い\u0000 '; drop table project; --\n\n".getBytes(UTF_8);
    double counted = meters.counter("kbi.factory.specs.versions").count();

    MvcResult created =
        submit(team.developer(), team.project(), first)
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", "/v1/projects/" + team.project() + "/inputs/1"))
            .andExpect(jsonPath("$.version").value(1))
            .andExpect(jsonPath("$.author").value(team.developer()))
            .andReturn();
    submit(team, "changed").andExpect(jsonPath("$.version").value(2));

    MvcResult read =
        read(team.admin(), team.project(), 1)
            .andExpect(status().isOk())
            .andExpect(content().contentType(MARKDOWN))
            .andExpect(
                header().string("Content-Disposition", "attachment; filename=\"input-1.md\""))
            .andReturn();
    assertThat(read.getResponse().getContentAsByteArray()).isEqualTo(first);
    String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(first));
    assertThat(read.getResponse().getHeader("ETag")).isEqualTo("\"" + digest + "\"");
    assertThat(body(created).get("sha256").asString()).isEqualTo(digest);
    assertThat(body(created).get("sizeBytes").asLong()).isEqualTo(first.length);
    MvcResult listed =
        list(team.developer(), team.project(), "")
            .andExpect(jsonPath("$.items[0].sha256").value(digest))
            .andExpect(jsonPath("$.items[1].version").value(2))
            .andReturn();
    assertThat(Contract.responseViolations(created)).isEmpty();
    assertThat(Contract.responseViolations(listed)).isEmpty();
    assertThat(meters.counter("kbi.factory.specs.versions").count()).isEqualTo(counted + 2);
    assertThat(
            database.count(
                "select count(*) from audit_event where project_id = ?::uuid"
                    + " and action_name = 'INPUT_SUBMITTED' and actor_subject = ?",
                team.project(),
                team.developer()))
        .isEqualTo(2);
  }

  @Test
  @Tag("API-008")
  void pagesVersions() throws Exception {
    Team team = team();
    for (String text : List.of("a", "b", "c")) {
      submit(team, text).andExpect(status().isCreated());
    }

    MvcResult first =
        list(team.developer(), team.project(), "?limit=2")
            .andExpect(jsonPath("$.items.length()").value(2))
            .andReturn();
    String cursor = body(first).get("nextCursor").asString();
    list(team.developer(), team.project(), "?limit=2&cursor=" + cursor)
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].version").value(3))
        .andExpect(jsonPath("$.nextCursor").doesNotExist());
    list(team.developer(), team.project(), "?cursor=YWJj").andExpect(status().isBadRequest());
    list(team.developer(), team.project(), "?limit=101").andExpect(status().isBadRequest());
  }

  @Test
  @Tag("INPUT-02")
  void refusesInputAboveOneMebibyteAndStoresNoVersion() throws Exception {
    Team team = team();
    byte[] tooLarge = "x".repeat(2 * MIB).getBytes(UTF_8);

    MvcResult refused =
        submit(team.developer(), team.project(), tooLarge)
            .andExpect(status().isContentTooLarge())
            .andExpect(jsonPath("$.code").value("REQUEST_TOO_LARGE"))
            .andReturn();
    submit(team.developer(), team.project(), "x".repeat(MIB + 1).getBytes(UTF_8))
        .andExpect(status().isContentTooLarge());

    assertThat(Contract.responseViolations(refused)).isEmpty();
    assertThat(versions(team.project())).isZero();
    submit(team.developer(), team.project(), "x".repeat(MIB).getBytes(UTF_8))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.sizeBytes").value(MIB));
  }

  @Test
  @Tag("API-006")
  @Tag("INPUT-01")
  @Tag("INPUT-03")
  @Tag("INPUT-04")
  void refusesWhatIsNotTextMarkdown() throws Exception {
    Team team = team();
    String token = issuer.token(team.developer());

    perform(
            post("/v1/projects/{id}/inputs", team.project())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"),
            token)
        .andExpect(status().isUnsupportedMediaType());
    submit(team.developer(), team.project(), new byte[] {(byte) 0xC3, 0x28})
        .andExpect(status().isBadRequest());
    submit(team.developer(), team.project(), new byte[0]).andExpect(status().isBadRequest());
    read(team.developer(), team.project(), 0).andExpect(status().isBadRequest());
    assertThat(versions(team.project())).isZero();
  }

  @Test
  @Tag("API-003")
  void answersNotFoundForMissingVersion() throws Exception {
    Team team = team();

    read(team.developer(), team.project(), 7)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("INPUT_NOT_FOUND"));
  }

  @Test
  @Tag("AUTHZ-001")
  @Tag("AUTHZ-002")
  @Tag("AUTHZ-02")
  @Tag("AUTHZ-07")
  void onlyDevelopersSubmitAndEveryMemberReads() throws Exception {
    Team team = team();
    submit(team, "text").andExpect(status().isCreated());

    submit(team.admin(), team.project(), "text".getBytes(UTF_8)).andExpect(status().isForbidden());
    list(team.admin(), team.project(), "").andExpect(status().isOk());
    read(team.admin(), team.project(), 1).andExpect(status().isOk());
    assertThat(versions(team.project())).isEqualTo(1);
  }

  @Test
  @Tag("TENANT-001")
  @Tag("TENANT-002")
  @Tag("TENANT-004")
  @Tag("AUTHZ-004")
  @Tag("AUTHZ-03")
  void hidesInputsOfProjectsOfOthers() throws Exception {
    Team own = team();
    Team other = team();
    submit(other, "secret").andExpect(status().isCreated());

    read(own.developer(), other.project(), 1).andExpect(status().isNotFound());
    list(own.developer(), other.project(), "").andExpect(status().isNotFound());
    submit(own.developer(), other.project(), "mine".getBytes(UTF_8))
        .andExpect(status().isNotFound());
    // A version number of another project says nothing about this one.
    read(own.developer(), own.project(), 1).andExpect(status().isNotFound());
    assertThat(versions(other.project())).isEqualTo(1);
  }

  @Test
  void refusesRequestWithoutToken() throws Exception {
    mvc.perform(get("/v1/projects/{id}/inputs", unique("any")))
        .andExpect(status().isUnauthorized());
  }

  @Test
  @Tag("CON-002")
  @Tag("CON-003")
  @Tag("CON-007")
  void numbersConcurrentSubmissionsWithoutGapOrDuplicate() throws Exception {
    Team team = team();

    List<Callable<Integer>> attempts =
        IntStream.range(0, 8)
            .<Callable<Integer>>mapToObj(attempt ->
                () -> submit(team, "attempt " + attempt).andReturn().getResponse().getStatus())
            .toList();

    List<Integer> statuses = Concurrently.run(attempts);

    assertThat(statuses).containsOnly(201);
    assertThat(
            database.count(
                "select count(distinct version_number) * 100 + max(version_number)"
                    + " from input_version where project_id = ?::uuid",
                team.project()))
        .isEqualTo(808);
  }
}
