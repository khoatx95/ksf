package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.domain.model.ErasureRequest;
import com.kbi.etl.domain.model.Person;
import java.util.UUID;

/** Asks for the erasure of a person. */
public interface RequestErasureUseCase {

  /** Takes the request; the erasure itself takes days. */
  ErasureRequest request(Caller caller, Person person);

  /** One request. */
  ErasureRequest read(Caller caller, UUID id);

  /** The requests, the latest first. */
  Page<ErasureRequest> list(Caller caller, PageQuery page);
}
