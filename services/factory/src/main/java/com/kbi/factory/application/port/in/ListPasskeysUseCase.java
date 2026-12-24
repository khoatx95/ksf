package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.Passkey;
import java.util.List;

/** Lists the caller's passkeys. */
public interface ListPasskeysUseCase {

  /** The passkeys, oldest first. */
  List<Passkey> list(Caller caller);
}
