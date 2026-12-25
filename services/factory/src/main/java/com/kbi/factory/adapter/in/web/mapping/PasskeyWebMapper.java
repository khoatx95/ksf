package com.kbi.factory.adapter.in.web.mapping;

import com.kbi.factory.adapter.in.web.dto.response.PasskeyPageResponse;
import com.kbi.factory.adapter.in.web.dto.response.PasskeyResponse;
import com.kbi.factory.domain.model.Passkey;
import java.util.List;

/** Maps passkeys to their responses. */
public final class PasskeyWebMapper {

  private PasskeyWebMapper() {}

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
        passkeys.subList(start, end).stream().map(PasskeyWebMapper::toResponse).toList(),
        end < passkeys.size() ? CursorCodec.encode(Integer.toString(end)) : null);
  }
}
