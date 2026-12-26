package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.Secret;
import com.kbi.etl.domain.model.SecretReference;

/** Reads credentials where they are kept (Vault). */
public interface SecretStore {

  /** The credential as it is now, at most a few minutes old (PRD-015 NFR-003). */
  Secret read(SecretReference reference);
}
