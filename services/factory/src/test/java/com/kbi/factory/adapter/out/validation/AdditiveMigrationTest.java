package com.kbi.factory.adapter.out.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.factory.domain.model.MigrationFile;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AdditiveMigrationTest {

  private final SchemaSubmissionChecker checker = new SchemaSubmissionChecker();

  @ParameterizedTest
  @ValueSource(
      strings = {
        "create table a (id int);",
        "create unique index ix on a (id);",
        "create sequence s;",
        "create type mood as enum ('ok');",
        "comment on table a is 'x; drop table a';",
        "grant select on a to app;",
        "insert into a (id) values (1);",
        "alter table a add column b text, add constraint ck check (length(b) > 0);",
        "alter table if exists only app.a add b numeric(10, 2);",
        "alter type mood add value 'sad';",
        "-- drop table a\ncreate table b (id int);",
      })
  void takesWhatOnlyAdds(String sql) {
    assertThat(checker.checkAdditive(List.of(new MigrationFile("V2__x.sql", sql)))).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "drop table a;",
        "truncate a;",
        "delete from a;",
        "update a set id = 1;",
        "alter table a drop column b;",
        "alter table a add column c int, drop column b;",
        "alter table a rename column b to c;",
        "alter table a alter column b type int;",
        "alter table a;",
        "alter index ix rename to other;",
        "create or replace view v as select 1;",
        "create function f() returns int language sql as 'select 1';",
        "revoke select on a from app;",
      })
  void refusesWhatChangesOrRemoves(String sql) {
    assertThat(checker.checkAdditive(List.of(new MigrationFile("V2__x.sql", sql))))
        .singleElement()
        .satisfies(error -> assertThat(error.location()).isEqualTo("db/migration/V2__x.sql:1:1"));
  }

  @Test
  void namesEveryStatementThatDoesMoreThanAdd() {
    MigrationFile file =
        new MigrationFile("V2__x.sql", "create table b (id int);\ndrop table a;\ndrop table c;");

    assertThat(checker.checkAdditive(List.of(file)))
        .extracting(error -> error.location())
        .containsExactly("db/migration/V2__x.sql:2:1", "db/migration/V2__x.sql:3:1");
  }
}
