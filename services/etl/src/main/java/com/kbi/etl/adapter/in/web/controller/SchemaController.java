package com.kbi.etl.adapter.in.web.controller;

import com.kbi.etl.adapter.in.web.dto.response.SchemaResponse;
import com.kbi.etl.adapter.in.web.security.CallerResolver;
import com.kbi.etl.application.port.in.ReadSchemaUseCase;
import com.kbi.etl.application.port.in.RegisterSchemaUseCase;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceSchema;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The schemas of the sources (PRD-017 FR-005). */
@RestController
@RequestMapping(path = "/v1/sources/{name}/schema", produces = MediaType.APPLICATION_JSON_VALUE)
public class SchemaController {

  private final RegisterSchemaUseCase registerSchema;
  private final ReadSchemaUseCase readSchema;
  private final JsonMapper json;

  /** Serves the schemas with the use cases. */
  public SchemaController(
      RegisterSchemaUseCase registerSchema, ReadSchemaUseCase readSchema, JsonMapper json) {
    this.registerSchema = registerSchema;
    this.readSchema = readSchema;
    this.json = json;
  }

  /** GET /v1/sources/{name}/schema. */
  @GetMapping
  public SchemaResponse get(Authentication authentication, @PathVariable String name) {
    return toResponse(
        readSchema.readSchema(CallerResolver.resolve(authentication), new SourceName(name)));
  }

  /** PUT /v1/sources/{name}/schema. */
  @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  public SchemaResponse register(
      Authentication authentication, @PathVariable String name, @RequestBody JsonNode schema) {
    return toResponse(
        registerSchema.register(
            CallerResolver.resolve(authentication),
            new SourceName(name),
            json.writeValueAsString(schema)));
  }

  private SchemaResponse toResponse(SourceSchema schema) {
    return new SchemaResponse(
        schema.version(), json.readTree(schema.document()), schema.changedAt(), schema.changedBy());
  }
}
