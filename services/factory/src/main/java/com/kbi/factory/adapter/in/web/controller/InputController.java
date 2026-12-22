package com.kbi.factory.adapter.in.web.controller;

import com.kbi.factory.adapter.in.web.dto.response.InputPageResponse;
import com.kbi.factory.adapter.in.web.dto.response.InputVersionResponse;
import com.kbi.factory.adapter.in.web.mapping.InputWebMapper;
import com.kbi.factory.adapter.in.web.security.CallerResolver;
import com.kbi.factory.application.model.command.SubmitInputCommand;
import com.kbi.factory.application.model.query.ListInputsQuery;
import com.kbi.factory.application.model.result.InputContent;
import com.kbi.factory.application.port.in.ListInputsUseCase;
import com.kbi.factory.application.port.in.ReadInputUseCase;
import com.kbi.factory.application.port.in.SubmitInputUseCase;
import com.kbi.factory.domain.model.InputVersion;
import com.kbi.factory.domain.model.ProjectId;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The input API of PRD-002, present only when {@code factory.features.specs} is on. */
@RestController
@RequestMapping("/v1/projects/{projectId}/inputs")
public class InputController {

  /** The media type of an input. */
  public static final String MARKDOWN = "text/markdown";

  private static final MediaType MARKDOWN_UTF_8 =
      new MediaType("text", "markdown", StandardCharsets.UTF_8);

  private final SubmitInputUseCase submitInput;
  private final ListInputsUseCase listInputs;
  private final ReadInputUseCase readInput;

  /** Serves the input API with the use cases. */
  public InputController(
      SubmitInputUseCase submitInput, ListInputsUseCase listInputs, ReadInputUseCase readInput) {
    this.submitInput = submitInput;
    this.listInputs = listInputs;
    this.readInput = readInput;
  }

  /** POST /v1/projects/{projectId}/inputs. */
  @PostMapping(consumes = MARKDOWN, produces = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<InputVersionResponse> submit(
      Authentication authentication, @PathVariable UUID projectId, @RequestBody byte[] content) {
    SubmitInputCommand command =
        InputWebMapper.toCommand(projectId, content)
            .orElseThrow(() ->
                new ResponseStatusException(HttpStatus.BAD_REQUEST, "The input is not UTF-8 text"));
    InputVersion version = submitInput.submit(CallerResolver.resolve(authentication), command);
    return ResponseEntity.created(
            URI.create("/v1/projects/" + projectId + "/inputs/" + version.number()))
        .body(InputWebMapper.toResponse(version));
  }

  /** GET /v1/projects/{projectId}/inputs. */
  @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
  public InputPageResponse list(
      Authentication authentication,
      @PathVariable UUID projectId,
      @RequestParam(defaultValue = "" + ListInputsQuery.DEFAULT_LIMIT)
          @Min(1)
          @Max(ListInputsQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false) @Size(min = 1, max = 16) @Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    int after =
        cursor == null
            ? 0
            : InputWebMapper.toAfterNumber(cursor)
                .orElseThrow(
                    () -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid cursor"));
    return InputWebMapper.toResponse(
        listInputs.list(
            CallerResolver.resolve(authentication),
            new ListInputsQuery(new ProjectId(projectId), limit, after)));
  }

  /** GET /v1/projects/{projectId}/inputs/{version}: the content, byte for byte. */
  @GetMapping(path = "/{version}", produces = MARKDOWN)
  public ResponseEntity<byte[]> read(
      Authentication authentication,
      @PathVariable UUID projectId,
      @PathVariable @Min(1) int version) {
    InputContent found =
        readInput.read(CallerResolver.resolve(authentication), new ProjectId(projectId), version);
    return ResponseEntity.ok()
        .contentType(MARKDOWN_UTF_8)
        .eTag("\"" + found.version().digest().value() + "\"")
        // A browser saves the text instead of rendering it; the name is the service's own.
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment().filename("input-" + version + ".md").build().toString())
        .body(found.content().toByteArray());
  }
}
