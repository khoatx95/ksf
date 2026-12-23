package com.kbi.factory.adapter.out.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.MigrationFile;
import com.kbi.factory.domain.model.SubmissionError;
import com.kbi.factory.support.Submissions;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class SchemaSubmissionCheckerTest {

  private static final SchemaSubmissionChecker CHECKER = new SchemaSubmissionChecker();
  private static final JsonMapper JSON = JsonMapper.builder().build();

  private static List<SubmissionError> contract(String openApi) {
    return CHECKER.checkDesign(new DesignDocument(openApi, List.of()));
  }

  private static List<SubmissionError> sql(String sql) {
    return CHECKER.checkDesign(
        new DesignDocument(
            Submissions.CONTRACT, List.of(new MigrationFile("V1__schema.sql", sql))));
  }

  @Test
  void acceptsValidSpecAndListsUnansweredQuestions() {
    var check = CHECKER.checkSpec(JSON.writeValueAsString(Submissions.spec()));

    assertThat(check.errors()).isEmpty();
    var outline = java.util.Objects.requireNonNull(check.outline());
    assertThat(outline.problems()).isEmpty();
    assertThat(outline.ruleIds()).containsExactly("BR-001");
    assertThat(outline.unansweredQuestions()).containsExactly(Submissions.UNANSWERED);
  }

  @Test
  void reportsEverySpecErrorWithItsLocation() {
    var check =
        CHECKER.checkSpec(
            """
            {"entities": [], "rules": [{"id": "1", "statement": " "}], "useCases": "none",
             "openQuestions": [{"question": "Why?"}]}
            """);

    assertThat(check.outline()).isNull();
    assertThat(check.errors())
        .extracting(SubmissionError::location)
        .contains(
            "spec#",
            "spec#/entities",
            "spec#/rules/0/id",
            "spec#/rules/0/statement",
            "spec#/useCases",
            "spec#/openQuestions/0");
  }

  @Test
  void acceptsValidDesign() {
    assertThat(
            CHECKER.checkDesign(new DesignDocument(Submissions.CONTRACT, Submissions.migrations())))
        .isEmpty();
  }

  @Test
  void acceptsAnOpenApi30ContractAndRefusesOtherVersions() {
    assertThat(contract("{openapi: 3.0.3, info: {title: a, version: '1'}, paths: {}}")).isEmpty();
    assertThat(contract("{swagger: '2.0'}"))
        .extracting(SubmissionError::location)
        .containsExactly("openapi.yaml#/openapi");
  }

  @Test
  void locatesEveryContractError() {
    var errors =
        contract(
            """
            openapi: 3.1.0
            info: {title: a}
            paths:
              /a:
                get:
                  responses:
                    "200":
                      description: ok
                      content:
                        application/json:
                          schema: {type: strin}
                    default: {$ref: "#/components/responses/Missing"}
            components:
              schemas:
                A: {$ref: "other.yaml#/A"}
                B:
                  type: object
                  properties:
                    example: {$ref: "#/components/schemas/Gone"}
                  example: {$ref: "only data"}
            """);

    assertThat(errors)
        .extracting(SubmissionError::location)
        .contains(
            "openapi.yaml#/info",
            "openapi.yaml#/paths/~1a/get/responses/200/content/application~1json/schema/type",
            "openapi.yaml#/paths/~1a/get/responses/default/$ref",
            "openapi.yaml#/components/schemas/A/$ref",
            "openapi.yaml#/components/schemas/B/properties/example/$ref")
        .noneMatch(location -> location.contains("/B/example"));
    assertThat(errors).noneMatch(error -> error.message().contains("is not evaluated"));
  }

  @Test
  void refusesAnUnknownKeyByItself() {
    assertThat(contract("{openapi: 3.1.0, info: {title: a, version: '1'}, paths: {a: {}}}"))
        .extracting(SubmissionError::location)
        .containsExactly("openapi.yaml#/paths");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "openapi: 3.1.0\n info: [",
        "openapi: 3.1.0\nopenapi: 3.0.0\n",
        "openapi: 3.1.0\n---\nopenapi: 3.1.0\n",
        "openapi: 3.1.0\ninfo: &info {title: a, version: '1'}\nx-other: *info\n"
      })
  void refusesWhatIsNotOnePlainDocument(String document) {
    assertThat(contract(document))
        .singleElement()
        .satisfies(error -> assertThat(error.location()).startsWith("openapi.yaml"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "create type mood as enum ('a', 'b');",
        "create extension if not exists pgcrypto",
        "create table t (a int unique nulls not distinct, b int,"
            + " unique nulls distinct (a, b));",
        "create table p (id int, at date) partition by range (at);",
        "create unique index concurrently uk_a on t (lower(a)) include (b) where b is not null;",
        "alter table t add constraint ck_t check (a > 0) not valid;",
        "create function f() returns trigger language plpgsql as $$ begin return new; end; $$;",
        "create policy p on t using (tenant = current_setting('app.tenant'));",
        "insert into t (a) values (';') on conflict do nothing;"
      })
  void acceptsPostgreSql(String sql) {
    assertThat(sql(sql)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "create table t (id uuid,, b int);",
        "create table t (id uuid not null,);",
        "create tabel t (id int);",
        "create table t (a int default );",
        "create table t (a int primary kye);",
        "create table t (a int) garbage here;",
        "create table t (a int) create table u (b int);",
        "create table t (a text default 'x);",
        "create table t (a int); /* never closed",
        "do $$ begin perform 1; end",
        "selec 1;",
        "-- nothing but a comment"
      })
  void refusesWhatPostgreSqlWouldNotParse(String sql) {
    assertThat(sql(sql))
        .isNotEmpty()
        .allSatisfy(
            error -> assertThat(error.location()).startsWith("db/migration/V1__schema.sql"));
  }

  @Test
  void namesEveryWrongStatementAtItsLineAndColumn() {
    var errors =
        sql(
            """
            create table a (id int);
            create tabel b (id int);
            create table c (id int);  create table d (id int primary kye);
            """);

    assertThat(errors)
        .extracting(SubmissionError::location)
        .containsExactly("db/migration/V1__schema.sql:2:8", "db/migration/V1__schema.sql:3:58");
  }

  @Test
  void refusesNestingThatWouldExhaustTheParser() {
    String brackets = "select " + "(".repeat(5000) + "1" + ")".repeat(5000) + ";";
    String negations = "select " + "not ".repeat(100_000) + "true;";

    assertThat(sql(brackets))
        .extracting(SubmissionError::message)
        .containsExactly("The statement is nested too deeply to check");
    // Whether the thread's stack suffices or not, the check answers.
    sql(negations);
  }

  /** Sizes near the limit, each of which took minutes before (NFR-001 allows five seconds). */
  @Test
  void answersSoonForLargeSubmissionFullOfErrors() {
    StringBuilder paths =
        new StringBuilder("openapi: 3.1.0\ninfo: {title: a, version: '1'}\npaths:\n");
    for (int index = 0; paths.length() < 500_000; index++) {
      paths.append("  /p").append(index).append(": {get: {bogus: 1}}\n");
    }
    String sum = "select " + "1+".repeat(500_000) + "+ ;";

    assertTimeoutPreemptively(
        Duration.ofSeconds(60),
        () -> {
          assertThat(contract(paths.toString())).hasSizeGreaterThan(1000);
          assertThat(sql(sum))
              .extracting(SubmissionError::location)
              .containsExactly("db/migration/V1__schema.sql:1:1000009");
        });
  }

  @Test
  void acceptsTheMigrationsOfThisService() throws IOException {
    try (Stream<Path> files = Files.list(Path.of("src/main/resources/db/migration"))) {
      for (Path file : files.toList()) {
        assertThat(sql(Files.readString(file, StandardCharsets.UTF_8)))
            .as(file.toString())
            .isEmpty();
      }
    }
  }
}
