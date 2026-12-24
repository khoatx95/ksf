package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.CodeUploadEntity;
import com.kbi.factory.adapter.out.persistence.entity.CodeUploadPartEntity;
import com.kbi.factory.adapter.out.persistence.entity.CodeUploadPartKey;
import com.kbi.factory.adapter.out.persistence.repository.CodeUploadPartRepository;
import com.kbi.factory.adapter.out.persistence.repository.CodeUploadRepository;
import com.kbi.factory.application.model.command.CodeUploadCommand;
import com.kbi.factory.application.model.result.SubmissionRecord;
import com.kbi.factory.application.model.result.UploadProgress;
import com.kbi.factory.application.port.out.CodeUploadStore;
import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.SubmissionKind;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/** Keeps uploads in PostgreSQL; the parts of one run are taken one at a time. */
public final class CodeUploadStoreAdapter implements CodeUploadStore {

  /** More than an upload has parts: the queries stay bounded. */
  private static final Limit MOST = Limit.of(1000);

  private final CodeUploadRepository uploads;
  private final CodeUploadPartRepository parts;
  private final TransactionOperations transactions;

  /** Stores through the repositories. */
  public CodeUploadStoreAdapter(
      CodeUploadRepository uploads,
      CodeUploadPartRepository parts,
      TransactionOperations transactions) {
    this.uploads = uploads;
    this.parts = parts;
    this.transactions = transactions;
  }

  @Override
  public UploadProgress add(CodeUploadCommand upload, int number, String data) {
    SubmissionRecord request = upload.submission().request();
    Instant at = upload.submission().at();
    return Objects.requireNonNull(
        transactions.execute(status -> {
          CodeUploadEntity kept = open(upload);
          UUID runId = request.runId().value();
          SubmissionRecord started = started(kept);
          if (started.equals(request) && kept.getPartCount() == upload.total()) {
            parts.insertIfNew(
                runId,
                number,
                data,
                data.getBytes(StandardCharsets.UTF_8).length,
                at,
                request.holder());
          }
          return new UploadProgress(
              started,
              kept.getPartCount(),
              parts
                  .findById(new CodeUploadPartKey(runId, number))
                  .map(CodeUploadPartEntity::getPartText)
                  .orElse(""),
              new HashSet<>(parts.numbers(runId, MOST)),
              parts.bytes(runId));
        }));
  }

  @Override
  public List<String> parts(RunId runId) {
    return parts.texts(runId.value(), MOST);
  }

  @Override
  public void discard(RunId runId) {
    transactions.executeWithoutResult(status -> uploads.deleteUpload(runId.value()));
  }

  @Override
  public int discardStartedBefore(Instant cutoff) {
    return Objects.requireNonNull(
        transactions.execute(status -> uploads.deleteStartedBefore(cutoff)));
  }

  /** The run's upload, locked: the one of this request, newly made if the run had another. */
  private CodeUploadEntity open(CodeUploadCommand upload) {
    SubmissionRecord request = upload.submission().request();
    Instant at = upload.submission().at();
    uploads.deleteOthers(request.runId().value(), request.requestId());
    uploads.insertIfNew(
        request.runId().value(),
        upload.submission().projectId().value(),
        request.requestId(),
        request.claimId().value(),
        request.holder(),
        request.digest().value(),
        upload.total(),
        at);
    uploads.lock(request.runId().value(), at);
    return uploads.findByRunId(request.runId().value()).orElseThrow();
  }

  private static SubmissionRecord started(CodeUploadEntity row) {
    return new SubmissionRecord(
        row.getRequestId(),
        SubmissionKind.CODE,
        new RunId(row.getId()),
        new ClaimId(row.getClaimId()),
        row.getHolderSubject(),
        new ContentDigest(row.getPayloadSha256()),
        0);
  }
}
