package com.kbi.etl.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.etl.domain.exception.InvalidSourceException;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** The rules of a source that need nothing else. */
class SourceDefinitionTest {

  private static SourceDefinition definition(
      SourceType type,
      @Nullable String endpoint,
      @Nullable String schedule,
      Map<String, String> options) {
    return new SourceDefinition(
        type,
        endpoint == null ? null : URI.create(endpoint),
        new DatasetName("orders"),
        schedule,
        "team",
        null,
        Classification.INTERNAL,
        null,
        options,
        true);
  }

  @Test
  void acceptsEachTypeWithItsOwnSchemeOnly() {
    for (SourceType type : SourceType.values()) {
      String endpoint = type.scheme().map(scheme -> scheme + "://db.example.com/x").orElse(null);
      assertThat(definition(type, endpoint, null, Map.of()).endpoint())
          .isEqualTo(endpoint == null ? null : URI.create(endpoint));
      String other = type.scheme().isPresent() ? "http://db.example.com/x" : "https://a.b/";
      assertThatThrownBy(() -> definition(type, other, null, Map.of()))
          .isInstanceOf(InvalidSourceException.class);
    }
    assertThatThrownBy(() -> definition(SourceType.REST_API, null, null, Map.of()))
        .isInstanceOf(InvalidSourceException.class);
  }

  @Test
  void schedulesOnlyWhatIsPulled() {
    assertThatThrownBy(() -> definition(SourceType.WEBHOOK, null, "0 * * * *", Map.of()))
        .isInstanceOf(InvalidSourceException.class);
  }

  @Test
  void refusesOptionsThatLookLikeCredentials() {
    for (String name : List.of("password", "api-key", "x.token", "client-secret", "Upper")) {
      assertThatThrownBy(() -> definition(SourceType.WEBHOOK, null, null, Map.of(name, "v")))
          .isInstanceOf(InvalidSourceException.class);
    }
    Map<String, String> many =
        IntStream.range(0, 41).boxed().collect(Collectors.toMap(i -> "o" + i, i -> "v"));
    assertThatThrownBy(() -> definition(SourceType.WEBHOOK, null, null, many))
        .isInstanceOf(InvalidSourceException.class);
  }

  @Test
  void readsOptions() {
    SourceDefinition source =
        definition(SourceType.WEBHOOK, null, null, Map.of("fields", "a, b,,c", "size", "5"));
    assertThat(source.optionList("fields")).containsExactly("a", "b", "c");
    assertThat(source.optionList("none")).isEmpty();
    assertThat(source.option("size", "1")).isEqualTo("5");
    assertThat(source.option("other", "1")).isEqualTo("1");
  }

  @Test
  void takesCredentialsAsPathsOnly() {
    assertThat(new SecretReference("etl/sources/github").path()).isEqualTo("etl/sources/github");
    for (String value : List.of("ghp_abc", "etl", "etl/", "/etl/x", "etl/../x", "other/x")) {
      assertThatThrownBy(() -> new SecretReference(value))
          .isInstanceOf(InvalidSourceException.class)
          .hasMessageNotContaining(value + " ");
    }
  }

  @Test
  void namesAreLowercaseWords() {
    assertThat(new DatasetName("github-issues").tableName()).isEqualTo("github_issues");
    for (String name : List.of("", "A", "a_b", "-a", "a-", "1a", "a".repeat(64))) {
      assertThatThrownBy(() -> new SourceName(name)).isInstanceOf(InvalidSourceException.class);
      assertThatThrownBy(() -> new DatasetName(name)).isInstanceOf(InvalidSourceException.class);
    }
  }
}
