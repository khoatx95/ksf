package com.kbi.etl.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.etl.domain.exception.InvalidSourceException;
import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Options of REST and GraphQL sources. */
class ExtractionSettingsTest {

  private static ExtractionSettings settings(SourceType type, String... options) {
    Map<String, String> map = new HashMap<>();
    for (int i = 0; i < options.length; i += 2) {
      map.put(options[i], options[i + 1]);
    }
    return ExtractionSettings.of(
        new SourceDefinition(
            type,
            URI.create("https://api.example.com/x"),
            new DatasetName("x"),
            null,
            "team",
            null,
            Classification.INTERNAL,
            map.containsKey("auth") ? new SecretReference("etl/sources/x") : null,
            map,
            true));
  }

  @Test
  void readsEverything() {
    ExtractionSettings settings =
        settings(
            SourceType.REST_API,
            "pagination",
            "link",
            "page.size",
            "50",
            "page.size-param",
            "per_page",
            "changes.field",
            "/updated_at",
            "changes.param",
            "since",
            "personal.fields",
            "/user, /assignees",
            "masked.fields",
            "/title,/body",
            "partitions.values",
            "a,b",
            "partitions.param",
            "shard",
            "rate.per-minute",
            "30",
            "auth",
            "bearer");
    assertThat(settings.paging())
        .isEqualTo(
            new ExtractionSettings.Paging(Pagination.LINK, "", "", "cursor", "per_page", 50));
    assertThat(settings.changes())
        .isEqualTo(new ExtractionSettings.Changes("/updated_at", "since"));
    assertThat(settings.personalData())
        .isEqualTo(new PersonalData(List.of("/user", "/assignees"), List.of("/title", "/body")));
    assertThat(settings.partitions()).containsExactly("a", "b");
    assertThat(settings.requestsPerMinute()).isEqualTo(30);
    assertThat(settings.access().scheme()).isEqualTo(ExtractionSettings.Scheme.BEARER);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "pagination=pages",
        "pagination=cursor",
        "page.size=0",
        "page.size=10001",
        "page.size=many",
        "rate.per-minute=60001",
        "changes.field=updated_at",
        "changes.field=/a,/b",
        "personal.fields=user",
        "partitions.values=a,a",
        "auth=basic",
        "auth=oauth2",
        "oauth.endpoint=https://api.example.com/oauth",
        "graphql.query=query { x }"
      })
  void refusesWhatTheExtractorCannotUse(String option) {
    String[] parts = option.split("=", 2);
    assertThatThrownBy(() -> settings(SourceType.REST_API, parts[0], parts[1]))
        .isInstanceOf(InvalidSourceException.class);
  }

  @Test
  void readsWithGraphqlQueriesOnly() {
    assertThat(settings(SourceType.GRAPHQL_API, "graphql.query", "query { x }").query())
        .isEqualTo("query { x }");
    assertThatThrownBy(() -> settings(SourceType.GRAPHQL_API))
        .isInstanceOf(InvalidSourceException.class);
    assertThatThrownBy(() -> settings(SourceType.GRAPHQL_API, "graphql.query", "mutation { drop }"))
        .isInstanceOf(InvalidSourceException.class);
    assertThatThrownBy(() ->
            settings(
                SourceType.REST_API, "auth", "oauth2", "oauth.endpoint", "http://api.example.com/"))
        .isInstanceOf(InvalidSourceException.class);
  }
}
