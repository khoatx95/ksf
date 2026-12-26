package com.kbi.etl.adapter.in.web.mapping;

import com.kbi.etl.adapter.in.web.dto.request.SourceRequest;
import com.kbi.etl.adapter.in.web.dto.response.SourceDefinitionResponse;
import com.kbi.etl.adapter.in.web.dto.response.SourceResponse;
import com.kbi.etl.domain.exception.InvalidSourceException;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.SecretReference;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceDefinition;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** Maps sources between the API and the use cases. */
public final class SourceWebMapper {

  private SourceWebMapper() {}

  /** The definition in the request; refused when it breaks a rule. */
  public static SourceDefinition toDefinition(SourceRequest request) {
    String credential = request.credentialPath();
    return new SourceDefinition(
        request.type(),
        uri(request.endpoint()),
        new DatasetName(request.dataset()),
        request.schedule(),
        request.owner(),
        request.orderingKey(),
        request.classification(),
        credential == null ? null : new SecretReference(credential),
        Objects.requireNonNullElse(request.options(), Map.of()),
        request.enabled());
  }

  private static @Nullable URI uri(@Nullable String text) {
    if (text == null) {
      return null;
    }
    try {
      return new URI(text);
    } catch (URISyntaxException e) {
      // The text may hold a credential, so neither it nor the parser's message is passed on.
      InvalidSourceException invalid = new InvalidSourceException("The endpoint is not a URI");
      invalid.addSuppressed(e);
      throw invalid;
    }
  }

  /** One version of a source as the API shows it. */
  public static SourceResponse toResponse(Source source) {
    SourceDefinition definition = source.definition();
    URI endpoint = definition.endpoint();
    SecretReference credential = definition.credential();
    return new SourceResponse(
        source.name().value(),
        source.version(),
        new SourceDefinitionResponse(
            definition.type(),
            endpoint == null ? null : endpoint.toString(),
            definition.dataset().value(),
            definition.schedule(),
            definition.owner(),
            definition.orderingKey(),
            definition.classification(),
            credential == null ? null : credential.path(),
            definition.options(),
            definition.enabled()),
        source.changedAt(),
        source.changedBy());
  }
}
