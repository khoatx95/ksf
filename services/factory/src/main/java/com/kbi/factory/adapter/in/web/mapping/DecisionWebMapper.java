package com.kbi.factory.adapter.in.web.mapping;

import com.kbi.factory.adapter.in.web.dto.request.AssertionRequest;
import com.kbi.factory.adapter.in.web.dto.request.RegisterPasskeyRequest;
import com.kbi.factory.adapter.in.web.dto.response.DecisionResponse;
import com.kbi.factory.adapter.in.web.dto.response.PasskeyPageResponse;
import com.kbi.factory.adapter.in.web.dto.response.PasskeyResponse;
import com.kbi.factory.adapter.in.web.dto.response.ReviewResponse;
import com.kbi.factory.application.model.command.PasskeyAssertion;
import com.kbi.factory.application.model.command.PasskeyRegistrationResponse;
import com.kbi.factory.application.model.result.DecisionResult;
import com.kbi.factory.application.model.result.DesignComparison;
import com.kbi.factory.application.model.result.DesignReview;
import com.kbi.factory.application.model.result.DesignSnapshot;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.Passkey;
import java.util.Base64;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/** Between the bodies of passkeys, reviews and decisions and the application's records. */
public final class DecisionWebMapper {

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

  private DecisionWebMapper() {}

  /** The bytes in base64url. */
  public static String encode(Content content) {
    return ENCODER.encodeToString(content.toByteArray());
  }

  private static Content decode(String text) {
    try {
      return Content.wrap(Base64.getUrlDecoder().decode(text));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not base64url", e);
    }
  }

  /** The assertion of a request. */
  public static PasskeyAssertion toAssertion(AssertionRequest request) {
    return new PasskeyAssertion(
        decode(request.credentialId()),
        decode(request.clientDataJson()),
        decode(request.authenticatorData()),
        decode(request.signature()));
  }

  /** The registration of a request. */
  public static PasskeyRegistrationResponse toRegistration(RegisterPasskeyRequest request) {
    return new PasskeyRegistrationResponse(
        decode(request.credentialId()),
        decode(request.clientDataJson()),
        decode(request.attestationObject()));
  }

  /** The response body of a passkey. */
  public static PasskeyResponse toResponse(Passkey passkey) {
    return new PasskeyResponse(
        passkey.id().value(), passkey.name(), passkey.createdAt(), passkey.lastUsedAt());
  }

  /** The page of passkeys that starts at {@code from}. */
  public static PasskeyPageResponse toResponse(List<Passkey> passkeys, int from, int limit) {
    int start = Math.min(from, passkeys.size());
    int end = Math.min(start + limit, passkeys.size());
    return new PasskeyPageResponse(
        passkeys.subList(start, end).stream().map(DecisionWebMapper::toResponse).toList(),
        end < passkeys.size() ? CursorCodec.encode(Integer.toString(end)) : null);
  }

  /** The response body of a decision. */
  public static DecisionResponse toResponse(DecisionResult result) {
    return new DecisionResponse(
        RunWebMapper.toResponse(result.run()), result.approvals(), result.requiredApprovals());
  }

  /** The response body of a review. */
  public static ReviewResponse toResponse(DesignReview review) {
    return new ReviewResponse(
        RunWebMapper.toResponse(review.run()),
        design(review.current()),
        review.unansweredQuestions(),
        review.approvals().stream()
            .map(approval -> new ReviewResponse.Approval(approval.approver(), approval.at()))
            .toList(),
        review.requiredApprovals(),
        comparison(review.approved()),
        comparison(review.lastReviewed()),
        review.decidable());
  }

  private static ReviewResponse.Design design(DesignSnapshot snapshot) {
    return new ReviewResponse.Design(
        snapshot.revision().version(),
        snapshot.revision().specVersion(),
        snapshot.revision().digest().value(),
        JSON.readTree(snapshot.spec()),
        snapshot.design().openApi(),
        snapshot.design().migrations().stream()
            .map(file -> new ReviewResponse.Migration(file.path(), file.sql()))
            .toList());
  }

  private static ReviewResponse.@Nullable Comparison comparison(
      @Nullable DesignComparison comparison) {
    return comparison == null
        ? null
        : new ReviewResponse.Comparison(
            design(comparison.earlier()),
            comparison.breaking().stream()
                .map(change -> new ReviewResponse.Breaking(change.location(), change.description()))
                .toList());
  }
}
