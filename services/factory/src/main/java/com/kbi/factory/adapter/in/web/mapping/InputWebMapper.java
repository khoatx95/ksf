package com.kbi.factory.adapter.in.web.mapping;

import com.kbi.factory.adapter.in.web.dto.response.InputPageResponse;
import com.kbi.factory.adapter.in.web.dto.response.InputVersionResponse;
import com.kbi.factory.application.model.command.SubmitInputCommand;
import com.kbi.factory.application.model.result.InputPage;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.InputVersion;
import com.kbi.factory.domain.model.ProjectId;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

/** Maps input requests to the models of the use cases and results to response bodies. */
public final class InputWebMapper {

  private InputWebMapper() {}

  /**
   * The command of a submitted body; empty when the body is not UTF-8 text, which {@code
   * text/markdown} requires here.
   */
  public static Optional<SubmitInputCommand> toCommand(UUID projectId, byte[] body) {
    try {
      // A new decoder refuses malformed input instead of replacing it.
      StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(body));
    } catch (CharacterCodingException e) {
      return Optional.empty();
    }
    return Optional.of(new SubmitInputCommand(new ProjectId(projectId), Content.wrap(body)));
  }

  /** The number after which the page of a cursor starts; empty when it is not a cursor. */
  public static Optional<Integer> toAfterNumber(String cursor) {
    return CursorCodec.decode(cursor)
        .filter(text -> text.matches("[1-9][0-9]{0,8}"))
        .map(Integer::valueOf);
  }

  /** The response body of a result. */
  public static InputVersionResponse toResponse(InputVersion version) {
    return new InputVersionResponse(
        version.number(),
        version.author(),
        version.submittedAt(),
        version.digest().value(),
        version.sizeBytes());
  }

  /** The response body of a result. */
  public static InputPageResponse toResponse(InputPage page) {
    Integer next = page.nextAfterNumber();
    return new InputPageResponse(
        page.items().stream().map(InputWebMapper::toResponse).toList(),
        next == null ? null : CursorCodec.encode(next.toString()));
  }
}
