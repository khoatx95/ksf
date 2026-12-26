package com.kbi.etl.domain.model;

import com.kbi.etl.domain.exception.InvalidSourceException;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * How to read a REST or GraphQL source, from its options (PRD-017).
 *
 * @param query the GraphQL query; absent for REST
 */
public record ExtractionSettings(
    Paging paging,
    Changes changes,
    Access access,
    PersonalData personalData,
    List<String> partitions,
    String partitionParameter,
    int requestsPerMinute,
    @Nullable String query) {

  private static final int MAX_PARTITIONS = 64;
  private static final int MAX_RATE = 60_000;

  /**
   * How pages follow each other.
   *
   * @param recordsField where an answer holds its records, as a JSON pointer
   * @param nextField where an answer holds the cursor of the next page
   * @param nextParameter the parameter that carries the cursor or the offset
   * @param sizeParameter the parameter that carries the page size
   */
  public record Paging(
      Pagination kind,
      String recordsField,
      String nextField,
      String nextParameter,
      String sizeParameter,
      int size) {}

  /**
   * How the source tells what changed.
   *
   * @param field where a record says when it changed; absent for a source that is read in full
   * @param parameter the parameter that asks for changes since a value
   */
  public record Changes(@Nullable String field, @Nullable String parameter) {}

  /** How the credential is used. */
  public enum Scheme {
    NONE,
    BEARER,
    HEADER,
    OAUTH2
  }

  /**
   * How the service identifies itself.
   *
   * @param header the header that carries the key
   * @param endpoint where OAuth 2.0 client credentials give an access token
   */
  public record Access(
      Scheme scheme, String header, @Nullable URI endpoint, @Nullable String scope) {}

  /** Whether the orchestrator's extractor reads sources of this type. */
  public static boolean covers(SourceType type) {
    return type == SourceType.REST_API || type == SourceType.GRAPHQL_API;
  }

  /** Reads the options; refuses values that the extractor could not use. */
  public static ExtractionSettings of(SourceDefinition source) {
    Pagination kind = choice(source, "pagination", Pagination.class, Pagination.NONE);
    Paging paging =
        new Paging(
            kind,
            pointer(source, "records.field").orElse(""),
            pointer(source, "next.field").orElse(""),
            source.option("next.param", kind == Pagination.OFFSET ? "offset" : "cursor"),
            source.option("page.size-param", ""),
            number(source, "page.size", 100, 10_000));
    if (kind == Pagination.CURSOR && paging.nextField().isEmpty()) {
      throw new InvalidSourceException("Cursor pagination needs the option next.field");
    }
    List<String> partitions = source.optionList("partitions.values");
    if (partitions.size() > MAX_PARTITIONS || Set.copyOf(partitions).size() < partitions.size()) {
      throw new InvalidSourceException("Partitions are at most 64 different values");
    }
    return new ExtractionSettings(
        paging,
        new Changes(
            pointer(source, "changes.field").orElse(null),
            source.option("changes.param").orElse(null)),
        access(source),
        new PersonalData(pointers(source, "personal.fields"), pointers(source, "masked.fields")),
        partitions,
        source.option("partitions.param", "partition"),
        number(source, "rate.per-minute", 60, MAX_RATE),
        query(source));
  }

  private static Access access(SourceDefinition source) {
    Scheme scheme = choice(source, "auth", Scheme.class, Scheme.NONE);
    if (scheme != Scheme.NONE && source.credential() == null) {
      throw new InvalidSourceException("The option auth needs a credential path");
    }
    String endpoint = source.option("oauth.endpoint").orElse(null);
    if ((scheme == Scheme.OAUTH2) != (endpoint != null)) {
      throw new InvalidSourceException("The option oauth.endpoint belongs to auth oauth2");
    }
    return new Access(
        scheme,
        source.option("auth.header", "X-Api-Key"),
        endpoint == null ? null : httpsUri(endpoint),
        source.option("oauth.scope").orElse(null));
  }

  private static URI httpsUri(String text) {
    URI uri;
    try {
      uri = URI.create(text);
    } catch (IllegalArgumentException e) {
      throw new InvalidSourceException("The option oauth.endpoint is an address", e);
    }
    SourceDefinition.checkUri("https", uri);
    return uri;
  }

  private static @Nullable String query(SourceDefinition source) {
    String query = source.option("graphql.query").orElse(null);
    if ((source.type() == SourceType.GRAPHQL_API) != (query != null)) {
      throw new InvalidSourceException("The option graphql.query belongs to a GraphQL source");
    }
    // Reads only: the extractor repeats a request that failed (FR-006).
    if (query != null && !query.strip().startsWith("query")) {
      throw new InvalidSourceException("The option graphql.query starts with \"query\"");
    }
    return query;
  }

  private static <E extends Enum<E>> E choice(
      SourceDefinition source, String option, Class<E> type, E fallback) {
    String text = source.option(option).orElse(null);
    if (text == null) {
      return fallback;
    }
    for (E value : type.getEnumConstants()) {
      if (value.name().toLowerCase(Locale.ROOT).equals(text)) {
        return value;
      }
    }
    throw new InvalidSourceException("The option " + option + " has no such value");
  }

  private static int number(SourceDefinition source, String option, int fallback, int max) {
    String text = source.option(option).orElse(null);
    if (text == null) {
      return fallback;
    }
    if (text.matches("[1-9][0-9]{0,8}") && Integer.parseInt(text) <= max) {
      return Integer.parseInt(text);
    }
    throw new InvalidSourceException("The option " + option + " is a number from 1 to " + max);
  }

  private static Optional<String> pointer(SourceDefinition source, String option) {
    List<String> pointers = pointers(source, option);
    if (pointers.size() > 1) {
      throw new InvalidSourceException("The option " + option + " is one JSON pointer");
    }
    return pointers.stream().findFirst();
  }

  private static List<String> pointers(SourceDefinition source, String option) {
    List<String> pointers = source.optionList(option);
    if (pointers.stream().anyMatch(pointer -> !pointer.startsWith("/"))) {
      throw new InvalidSourceException("The option " + option + " holds JSON pointers");
    }
    return pointers;
  }
}
