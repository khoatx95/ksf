package com.kbi.etl.adapter.out.client;

import com.kbi.etl.application.model.query.SourcePageQuery;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.ExtractionSettings;
import com.kbi.etl.domain.model.Pagination;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Builds the request for a page and finds where the next one is. */
final class PageRequests {

  private static final Pattern NEXT =
      Pattern.compile("<([^<>]{1,4000})>\\s*;[^,<]*\\brel=\"?next\"?");

  private final JsonMapper json;

  PageRequests(JsonMapper json) {
    this.json = json;
  }

  /** The address of the page. */
  URI address(SourcePageQuery query) {
    URI endpoint = Objects.requireNonNull(query.source().definition().endpoint());
    String position = query.position();
    if (query.settings().query() != null) {
      return endpoint;
    }
    if (query.settings().paging().kind() == Pagination.LINK && position != null) {
      return URI.create(position);
    }
    StringBuilder address = new StringBuilder(endpoint.toString());
    char separator = endpoint.getRawQuery() == null ? '?' : '&';
    for (Map.Entry<String, Object> parameter : parameters(query).entrySet()) {
      address
          .append(separator)
          .append(encoded(parameter.getKey()))
          .append('=')
          .append(encoded(parameter.getValue().toString()));
      separator = '&';
    }
    return URI.create(address.toString());
  }

  private static String encoded(String text) {
    return URLEncoder.encode(text, StandardCharsets.UTF_8);
  }

  /** The body of a GraphQL request; absent for REST. */
  @Nullable String body(SourcePageQuery query) {
    String graphql = query.settings().query();
    return graphql == null
        ? null
        : json.writeValueAsString(Map.of("query", graphql, "variables", parameters(query)));
  }

  private static Map<String, Object> parameters(SourcePageQuery query) {
    ExtractionSettings settings = query.settings();
    ExtractionSettings.Paging paging = settings.paging();
    Map<String, Object> parameters = new LinkedHashMap<>();
    String since = query.since();
    String parameter = settings.changes().parameter();
    if (since != null && parameter != null) {
      parameters.put(parameter, since);
    }
    String partition = query.partition();
    if (partition != null) {
      parameters.put(settings.partitionParameter(), partition);
    }
    if (!paging.sizeParameter().isEmpty()) {
      parameters.put(paging.sizeParameter(), paging.size());
    }
    String position = query.position();
    if (paging.kind() == Pagination.OFFSET) {
      parameters.put(paging.nextParameter(), position == null ? 0 : Long.parseLong(position));
    } else if (position != null) {
      parameters.put(paging.nextParameter(), position);
    }
    return parameters;
  }

  /** The position after the page; absent when it was the last. */
  @Nullable String next(
      SourcePageQuery query, URI asked, HttpHeaders headers, JsonNode answer, int records) {
    ExtractionSettings.Paging paging = query.settings().paging();
    return switch (paging.kind()) {
      case NONE -> null;
      case LINK -> link(asked, headers);
      case OFFSET -> offset(query, records);
      case CURSOR -> cursor(query, answer);
    };
  }

  private static @Nullable String offset(SourcePageQuery query, int records) {
    String position = query.position();
    long offset = position == null ? 0 : Long.parseLong(position);
    return records < query.settings().paging().size() ? null : Long.toString(offset + records);
  }

  private static @Nullable String cursor(SourcePageQuery query, JsonNode answer) {
    JsonNode next = answer.at(query.settings().paging().nextField());
    String value = next.isMissingNode() || next.isNull() ? "" : next.asString();
    // The same cursor again would never end.
    return value.isEmpty() || value.equals(query.position()) ? null : value;
  }

  private static @Nullable String link(URI asked, HttpHeaders headers) {
    for (String header : headers.getOrEmpty(HttpHeaders.LINK)) {
      Matcher matcher = NEXT.matcher(header);
      if (matcher.find()) {
        URI next = asked.resolve(matcher.group(1));
        if (!sameOrigin(asked, next)) {
          throw new StepFailedException("The next page is on another host", null);
        }
        return next.toString();
      }
    }
    return null;
  }

  private static boolean sameOrigin(URI one, URI other) {
    return Objects.equals(one.getScheme(), other.getScheme())
        && Objects.equals(one.getRawAuthority(), other.getRawAuthority());
  }
}
