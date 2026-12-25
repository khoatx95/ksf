package com.kbi.factory.adapter.in.web.controller;

import com.kbi.factory.adapter.in.web.dto.request.RegisterPasskeyRequest;
import com.kbi.factory.adapter.in.web.dto.response.PasskeyOptionsResponse;
import com.kbi.factory.adapter.in.web.dto.response.PasskeyPageResponse;
import com.kbi.factory.adapter.in.web.dto.response.PasskeyResponse;
import com.kbi.factory.adapter.in.web.mapping.CursorCodec;
import com.kbi.factory.adapter.in.web.mapping.DecisionWebMapper;
import com.kbi.factory.adapter.in.web.mapping.PasskeyWebMapper;
import com.kbi.factory.adapter.in.web.security.CallerResolver;
import com.kbi.factory.adapter.in.web.security.ConsoleCallers;
import com.kbi.factory.application.model.command.RegisterPasskeyCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.PasskeyRegistrationOptions;
import com.kbi.factory.application.port.in.ListPasskeysUseCase;
import com.kbi.factory.application.port.in.RegisterPasskeyUseCase;
import com.kbi.factory.application.port.in.RemovePasskeyUseCase;
import com.kbi.factory.application.port.in.StartPasskeyRegistrationUseCase;
import com.kbi.factory.domain.model.Passkey;
import com.kbi.factory.domain.model.PasskeyId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The caller's passkeys (PRD-006 FR-009), present only when {@code factory.features.console} is on.
 */
@RestController
@RequestMapping(path = "/v1/passkeys", produces = MediaType.APPLICATION_JSON_VALUE)
public class PasskeyController {

  private final ListPasskeysUseCase listPasskeys;
  private final StartPasskeyRegistrationUseCase startRegistration;
  private final RegisterPasskeyUseCase registerPasskey;
  private final RemovePasskeyUseCase removePasskey;
  private final ConsoleCallers console;

  /** Serves the passkey API with the use cases. */
  public PasskeyController(
      ListPasskeysUseCase listPasskeys,
      StartPasskeyRegistrationUseCase startRegistration,
      RegisterPasskeyUseCase registerPasskey,
      RemovePasskeyUseCase removePasskey,
      ConsoleCallers console) {
    this.listPasskeys = listPasskeys;
    this.startRegistration = startRegistration;
    this.registerPasskey = registerPasskey;
    this.removePasskey = removePasskey;
    this.console = console;
  }

  /** GET /v1/passkeys. */
  @GetMapping
  public PasskeyPageResponse list(
      Authentication authentication,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit,
      @RequestParam(required = false) @Size(min = 1, max = 16) @Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    console.require(authentication);
    int from = 0;
    if (cursor != null) {
      from =
          CursorCodec.decode(cursor)
              .filter(text -> text.matches("[0-9]{1,3}"))
              .map(Integer::parseInt)
              .orElseThrow(
                  () -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid cursor"));
    }
    return PasskeyWebMapper.toResponse(
        listPasskeys.list(CallerResolver.resolve(authentication)), from, limit);
  }

  /** POST /v1/passkeys/challenges. */
  @PostMapping("/challenges")
  public PasskeyOptionsResponse startRegistration(Authentication authentication) {
    Caller caller = CallerResolver.resolve(authentication);
    PasskeyRegistrationOptions options =
        startRegistration.startRegistration(caller, console.authenticatedAt(authentication));
    return new PasskeyOptionsResponse(
        options.challengeId(),
        DecisionWebMapper.encode(options.challenge()),
        options.relyingPartyId(),
        DecisionWebMapper.encode(options.userHandle()),
        options.excluded().stream().map(DecisionWebMapper::encode).toList());
  }

  /** POST /v1/passkeys. */
  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<PasskeyResponse> register(
      Authentication authentication, @Valid @RequestBody RegisterPasskeyRequest request) {
    Passkey passkey =
        registerPasskey.register(
            CallerResolver.resolve(authentication),
            new RegisterPasskeyCommand(
                request.challengeId(),
                request.name(),
                DecisionWebMapper.toRegistration(request),
                console.authenticatedAt(authentication)));
    return ResponseEntity.created(URI.create("/v1/passkeys/" + passkey.id().value()))
        .body(PasskeyWebMapper.toResponse(passkey));
  }

  /** DELETE /v1/passkeys/{passkeyId}. */
  @DeleteMapping("/{passkeyId}")
  public ResponseEntity<Void> remove(Authentication authentication, @PathVariable UUID passkeyId) {
    removePasskey.remove(
        CallerResolver.resolve(authentication),
        new PasskeyId(passkeyId),
        console.authenticatedAt(authentication));
    return ResponseEntity.noContent().build();
  }
}
