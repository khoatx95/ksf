package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.result.CredentialStatus;
import com.kbi.etl.domain.model.SourceName;

/** Checks the credential of a source without showing it. */
public interface CheckCredentialUseCase {

  /** Which version of the credential is in use; operators only. */
  CredentialStatus check(Caller caller, SourceName name);
}
