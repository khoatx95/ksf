package com.kbi.etl.application.service.deletion;

import com.kbi.etl.application.model.command.ErasureTask;
import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.application.port.in.RequestErasureUseCase;
import com.kbi.etl.application.port.out.ErasureStore;
import com.kbi.etl.application.port.out.LakeDesign;
import com.kbi.etl.application.service.AuditTrail;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.domain.exception.InvalidRequestException;
import com.kbi.etl.domain.exception.ResourceNotFoundException;
import com.kbi.etl.domain.model.AuditAction;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.ErasureRequest;
import com.kbi.etl.domain.model.Person;
import com.kbi.etl.domain.model.Role;
import java.util.List;
import java.util.UUID;

/** Takes requests to erase a person (PRD-023 FR-007). */
public final class ErasureService implements RequestErasureUseCase {

  private final ErasureStore requests;
  private final LakeDesign design;
  private final AuditTrail audit;

  /** Keeps the requests in the store. */
  public ErasureService(ErasureStore requests, LakeDesign design, AuditPorts audit) {
    this.requests = requests;
    this.design = design;
    this.audit = new AuditTrail(audit);
  }

  @Override
  public ErasureRequest request(Caller caller, Person person) {
    caller.require(Role.ADMINISTRATOR);
    if (design.datasets().stream()
        .noneMatch(dataset -> dataset.care().persons().containsKey(person.kind()))) {
      throw new InvalidRequestException("UNKNOWN_PERSON_KIND", "No dataset has such persons");
    }
    ErasureRequest request =
        new ErasureRequest(
            UUID.randomUUID(), person.kind(), audit.now(), caller.subject(), null, List.of());
    AuditEvent event =
        audit.event(
            caller.subject(),
            AuditAction.ERASURE_REQUESTED,
            "erasure/" + request.id(),
            request.requestedAt());
    requests.insert(new ErasureTask(request, person, request.requestedAt()), event);
    audit.published(event);
    return request;
  }

  @Override
  public ErasureRequest read(Caller caller, UUID id) {
    caller.require(Role.OPERATOR);
    return requests.find(id).orElseThrow(() -> new ResourceNotFoundException("Erasure request"));
  }

  @Override
  public Page<ErasureRequest> list(Caller caller, PageQuery page) {
    caller.require(Role.OPERATOR);
    return Page.of(requests.list(page.limit() + 1, page.after()), page.limit(), requests::position);
  }
}
