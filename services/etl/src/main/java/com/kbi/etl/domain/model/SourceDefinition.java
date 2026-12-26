package com.kbi.etl.domain.model;

import com.kbi.etl.domain.exception.InvalidSourceException;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Everything a source's owner decides about it (PRD-015 FR-003).
 *
 * @param endpoint how to reach it; absent for sources that call this service
 * @param schedule when its job runs, as a five-field cron expression in UTC; absent for streams
 * @param orderingKey the field whose equal values keep their order
 * @param options settings of the module that reads the source, never a credential
 */
public record SourceDefinition(
    SourceType type,
    @Nullable URI endpoint,
    DatasetName dataset,
    @Nullable String schedule,
    String owner,
    @Nullable String orderingKey,
    Classification classification,
    @Nullable SecretReference credential,
    Map<String, String> options,
    boolean enabled) {

  private static final Pattern OPTION = Pattern.compile("[a-z][a-z0-9.-]{0,62}");
  private static final Pattern SECRET_OPTION =
      Pattern.compile(".*(password|passwd|secret|token|api-?key|credential).*");
  private static final int MAX_OPTIONS = 40;

  /** Checks what does not need the outside world. */
  public SourceDefinition {
    options = Map.copyOf(options);
    checkEndpoint(type, endpoint);
    checkOptions(options);
    if (schedule != null && !type.isPulled()) {
      throw new InvalidSourceException("Only a source that is pulled has a schedule");
    }
  }

  private static void checkEndpoint(SourceType type, @Nullable URI endpoint) {
    Optional<String> scheme = type.scheme();
    if (scheme.isEmpty()) {
      if (endpoint != null) {
        throw new InvalidSourceException("A source of this type calls us and has no endpoint");
      }
      return;
    }
    if (endpoint == null) {
      throw new InvalidSourceException("A source of this type needs an endpoint");
    }
    checkUri(scheme.get(), endpoint);
  }

  /** Refuses an address without TLS or a host, or with a credential in it. */
  static void checkUri(String scheme, URI endpoint) {
    if (!scheme.equalsIgnoreCase(endpoint.getScheme())) {
      throw new InvalidSourceException("The endpoint must use TLS: " + scheme + "://");
    }
    if (endpoint.getHost() == null || endpoint.getRawUserInfo() != null) {
      throw new InvalidSourceException("The endpoint needs a host and carries no credential");
    }
  }

  private static void checkOptions(Map<String, String> options) {
    if (options.size() > MAX_OPTIONS) {
      throw new InvalidSourceException("Too many options");
    }
    for (String name : options.keySet()) {
      if (!OPTION.matcher(name).matches()) {
        throw new InvalidSourceException("An option name is lowercase, with dots and hyphens");
      }
      if (SECRET_OPTION.matcher(name).matches()) {
        throw new InvalidSourceException("Options hold no credential; use a Vault path");
      }
    }
  }

  /** The option, or the fallback when it is not set. */
  public String option(String name, String fallback) {
    return options.getOrDefault(name, fallback);
  }

  /** The option, when it is set. */
  public Optional<String> option(String name) {
    return Optional.ofNullable(options.get(name));
  }

  /** The comma-separated values of an option; empty when it is not set. */
  public List<String> optionList(String name) {
    return option(name).stream()
        .flatMap(value -> Pattern.compile(",").splitAsStream(value))
        .map(String::strip)
        .filter(value -> !value.isEmpty())
        .toList();
  }
}
