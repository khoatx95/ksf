package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.DecidedContent;
import com.kbi.factory.adapter.out.persistence.entity.RunDecisionEntity;
import com.kbi.factory.adapter.out.persistence.entity.SignatureEvidence;
import com.kbi.factory.adapter.out.persistence.mapping.ProjectMapper;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunDecisionRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunRepository;
import com.kbi.factory.application.model.command.DecisionRecord;
import com.kbi.factory.application.model.command.RecordApprovalCommand;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.model.result.ApprovalTally;
import com.kbi.factory.application.port.out.DecisionStore;
import com.kbi.factory.application.port.out.RunStore;
import com.kbi.factory.domain.exception.ConcurrentRunChangeException;
import com.kbi.factory.domain.model.Approval;
import com.kbi.factory.domain.model.Decision;
import com.kbi.factory.domain.model.DesignRevision;
import com.kbi.factory.domain.model.ProjectId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Stores decisions in PostgreSQL. A decision shares one transaction with what it changes, and two
 * approvals of one run are taken one after the other through the lock on its row.
 */
public final class DecisionStoreAdapter implements DecisionStore {

  /** More than a project has members: the query stays bounded. */
  private static final Limit MOST = Limit.of(1000);

  private final RunDecisionRepository decisions;
  private final RunRepository runs;
  private final RunStore runStore;
  private final AuditEventRepository events;
  private final TransactionOperations transactions;

  /** Stores decisions, changing their runs through {@code runStore}. */
  public DecisionStoreAdapter(
      RunDecisionRepository decisions,
      RunRepository runs,
      RunStore runStore,
      AuditEventRepository events,
      TransactionOperations transactions) {
    this.decisions = decisions;
    this.runs = runs;
    this.runStore = runStore;
    this.events = events;
    this.transactions = transactions;
  }

  @Override
  public ApprovalTally approve(RecordApprovalCommand command) {
    return Objects.requireNonNull(
        transactions.execute(status -> {
          DecisionRecord decision = command.decision();
          UUID runId = decision.binding().runId().value();
          long expected = command.completion().after().version() - 1;
          if (runs.lockIfUnchanged(runId, expected) == 0) {
            throw new ConcurrentRunChangeException();
          }
          Map<String, Approval> before = approvalsOf(decision.design());
          boolean again = before.containsKey(decision.decidedBy());
          before.put(
              decision.decidedBy(), new Approval(decision.decidedBy(), decision.decidedAt()));
          int counted = (int) before.keySet().stream().filter(command.eligible()::contains).count();
          boolean completes = counted >= command.required();
          if (again && !completes) {
            return new ApprovalTally(counted, false);
          }
          save(decision, command.completion(), completes);
          if (completes) {
            runStore.apply(command.completion());
          } else {
            events.save(ProjectMapper.toEntity(command.recorded()));
          }
          return new ApprovalTally(counted, true);
        }));
  }

  @Override
  public void reject(DecisionRecord decision, RunChangeCommand change) {
    transactions.executeWithoutResult(status -> {
      // Changes the run first: it fails when the run changed.
      runStore.apply(change);
      save(decision, change, false);
    });
  }

  @Override
  public List<Approval> approvals(DesignRevision design) {
    return List.copyOf(approvalsOf(design).values());
  }

  @Override
  public Optional<Integer> lastApprovedDesign(ProjectId projectId, int otherThan) {
    return decisions.lastApproved(projectId.value(), otherThan);
  }

  @Override
  public Optional<Integer> lastDecidedDesign(ProjectId projectId, String subject, int otherThan) {
    return decisions.lastDecided(projectId.value(), subject, otherThan);
  }

  /** Each person who approved the version, with their first approval. */
  private Map<String, Approval> approvalsOf(DesignRevision design) {
    Map<String, Approval> approvals = new LinkedHashMap<>();
    decisions
        .onDesign(design.runId().value(), design.version(), Decision.APPROVE.name(), MOST)
        .forEach(row ->
            approvals.putIfAbsent(
                row.getApproverSubject(),
                new Approval(row.getApproverSubject(), row.getCreatedAt())));
    return approvals;
  }

  private void save(DecisionRecord decision, RunChangeCommand change, boolean completes) {
    var assertion = decision.assertion();
    decisions.save(
        new RunDecisionEntity(
            UUID.randomUUID(),
            new DecidedContent(
                decision.binding().runId().value(),
                change.after().projectId().value(),
                decision.design().version(),
                decision.binding().decision().name(),
                decision.binding().digest().value()),
            decision.decidedBy(),
            completes,
            new SignatureEvidence(
                assertion.credentialId().toByteArray(),
                assertion.clientDataJson().toByteArray(),
                assertion.authenticatorData().toByteArray(),
                assertion.signature().toByteArray(),
                decision.publicKey().toByteArray()),
            decision.decidedAt(),
            decision.decidedBy()));
  }
}
