package com.kbi.factory.adapter.in.scheduling;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.application.model.command.StoreArtifactCommand;
import com.kbi.factory.application.model.command.SubmitInputCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.PurgeResult;
import com.kbi.factory.application.port.in.NameArtifactByApprovalUseCase;
import com.kbi.factory.application.port.in.PurgeExpiredArtifactsUseCase;
import com.kbi.factory.application.port.in.ReadArtifactUseCase;
import com.kbi.factory.application.port.in.ReadInputUseCase;
import com.kbi.factory.application.port.in.StoreArtifactUseCase;
import com.kbi.factory.application.port.in.SubmitInputUseCase;
import com.kbi.factory.application.port.in.SupersedeArtifactUseCase;
import com.kbi.factory.application.port.out.ArtifactStore;
import com.kbi.factory.application.port.out.ContentStore;
import com.kbi.factory.domain.exception.ContentExpiredException;
import com.kbi.factory.domain.model.Artifact;
import com.kbi.factory.domain.model.ArtifactKind;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.support.ApiTest;
import com.kbi.factory.support.Concurrently;
import com.kbi.factory.support.MutableClock;
import com.kbi.factory.support.MutableClockConfig;
import com.kbi.factory.support.ObjectStorage;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.scheduling.support.SimpleTriggerContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The retention job against the real stores, with a clock the test moves (PRD-002 AC-005). */
@Import(MutableClockConfig.class)
class ArtifactPurgeIT extends ApiTest {

  /** Never comes due while the tests run, but shows in which zone the schedule is read. */
  private static final String LEAP_DAY = "0 17 3 29 2 *";

  @DynamicPropertySource
  static void schedule(DynamicPropertyRegistry registry) {
    registry.add("factory.storage.purge-cron", () -> LEAP_DAY);
  }

  @Autowired private ArtifactPurgeScheduler scheduler;
  @Autowired private PurgeExpiredArtifactsUseCase purge;
  @Autowired private StoreArtifactUseCase store;
  @Autowired private ReadArtifactUseCase reader;
  @Autowired private SupersedeArtifactUseCase superseder;
  @Autowired private NameArtifactByApprovalUseCase approvals;
  @Autowired private SubmitInputUseCase inputs;
  @Autowired private ReadInputUseCase inputReader;
  @Autowired private ContentStore contents;
  @Autowired private ArtifactStore metadata;
  @Autowired private MutableClock clock;
  @Autowired private List<ScheduledTaskHolder> schedules;

  private final Caller developer = new Caller(unique("dev"));

  private ProjectId project() throws Exception {
    String id = createProject(developer.subject());
    putMembers(
            issuer.token(developer.subject()),
            id,
            administratorAndDeveloper(0, developer.subject()))
        .andExpect(status().isOk());
    return new ProjectId(UUID.fromString(id));
  }

  private Artifact store(ProjectId project, ArtifactKind kind, String text) {
    return store.store(
        developer, new StoreArtifactCommand(project, kind, Content.wrap(text.getBytes(UTF_8))));
  }

  private long deletions(Artifact artifact) {
    return database.count(
        "select count(*) from audit_event where target_resource = ? and action_name = ?"
            + " and actor_subject = 'system:retention'",
        "artifact/" + artifact.id().value(),
        "ARTIFACT_CONTENT_DELETED");
  }

  @Test
  @Tag("JOB-001")
  @Tag("JOB-002")
  @Tag("JOB-004")
  @Tag("DB-004")
  @Tag("DB-009")
  void deletesExpiredContentAndKeepsEverythingElse() throws Exception {
    ProjectId project = project();
    inputs.submit(
        developer, new SubmitInputCommand(project, Content.wrap("input".getBytes(UTF_8))));
    final Artifact log = store(project, ArtifactKind.BUILD_LOG, "log");
    final Artifact current = store(project, ArtifactKind.CODE, "current");
    Artifact replaced = store(project, ArtifactKind.CODE, "replaced");
    Artifact approved = store(project, ArtifactKind.CODE, "approved");
    superseder.supersede(developer, project, replaced.id());
    superseder.supersede(developer, project, approved.id());
    approvals.nameByApproval(developer, project, approved.id());

    clock.advance(Duration.ofDays(92));
    scheduler.purgeExpiredContent();
    scheduler.purgeExpiredContent();

    for (Artifact gone : List.of(log, replaced)) {
      assertThat(contents.get(gone.storageKey())).isEmpty();
      assertThatThrownBy(() -> reader.read(developer, project, gone.id()))
          .isInstanceOf(ContentExpiredException.class);
      assertThat(metadata.find(project, gone.id()))
          .hasValueSatisfying(kept -> {
            assertThat(kept.digest()).isEqualTo(gone.digest());
            assertThat(kept.sizeBytes()).isEqualTo(gone.sizeBytes());
            assertThat(kept.contentDeletedAt()).isNotNull();
          });
      assertThat(deletions(gone)).isEqualTo(1);
    }
    for (Artifact kept : List.of(current, approved)) {
      assertThat(reader.read(developer, project, kept.id()).content().size())
          .isEqualTo(kept.sizeBytes());
      assertThat(deletions(kept)).isZero();
    }
    assertThat(inputReader.read(developer, project, 1).content().size()).isEqualTo(5);

    clock.advance(Duration.ofDays(274));
    scheduler.purgeExpiredContent();
    assertThat(contents.get(approved.storageKey())).isEmpty();
    assertThat(contents.get(current.storageKey())).isPresent();
  }

  @Test
  @Tag("TENANT-07")
  void actsForEachArtifactInItsOwnProject() throws Exception {
    ProjectId first = project();
    ProjectId second = project();
    Artifact ofFirst = store(first, ArtifactKind.BUILD_LOG, "first");
    Artifact ofSecond = store(second, ArtifactKind.BUILD_LOG, "second");
    clock.advance(Duration.ofDays(91));

    purge.purgeExpired();

    for (Artifact gone : List.of(ofFirst, ofSecond)) {
      assertThat(
              database.count(
                  "select count(*) from audit_event where target_resource = ? and project_id = ?"
                      + " and action_name = 'ARTIFACT_CONTENT_DELETED'",
                  "artifact/" + gone.id().value(),
                  gone.projectId().value()))
          .isEqualTo(1);
    }
  }

  @Test
  @Tag("JOB-005")
  @Tag("CON-006")
  void recordsEachDeletionOnceWhenInstancesRunTogether() throws Exception {
    ProjectId project = project();
    List<Artifact> logs =
        IntStream.range(0, 5)
            .mapToObj(n -> store(project, ArtifactKind.BUILD_LOG, "log " + n))
            .toList();
    clock.advance(Duration.ofDays(91));

    Callable<PurgeResult> run = purge::purgeExpired;
    List<PurgeResult> results = Concurrently.run(List.of(run, run, run));

    assertThat(results).allSatisfy(result -> assertThat(result.failures()).isEmpty());
    assertThat(logs).allSatisfy(log -> assertThat(deletions(log)).isEqualTo(1));
  }

  @Test
  @Tag("JOB-007")
  void finishesDeletionThatWasInterrupted() throws Exception {
    ProjectId project = project();
    Artifact log = store(project, ArtifactKind.BUILD_LOG, "log");
    clock.advance(Duration.ofDays(91));
    // What a run leaves behind that stops after its first step.
    assertThat(metadata.claimExpired(log.id(), clock.instant())).isTrue();
    assertThat(contents.get(log.storageKey())).isPresent();

    purge.purgeExpired();

    assertThat(contents.get(log.storageKey())).isEmpty();
    assertThat(deletions(log)).isEqualTo(1);
  }

  @Test
  @Tag("JOB-003")
  void takesAgainWhatFailedWhileStorageDidNotAnswer() throws Exception {
    ProjectId project = project();
    purge.purgeExpired();
    final Artifact log = store(project, ArtifactKind.BUILD_LOG, "log");
    clock.advance(Duration.ofDays(91));

    ObjectStorage.shared().pause();
    PurgeResult failed;
    try {
      failed = purge.purgeExpired();
    } finally {
      ObjectStorage.shared().unpause();
      awaitWrites();
    }

    assertThat(failed.failures()).anyMatch(failure -> failure.startsWith(log.id().value() + ":"));
    assertThat(deletions(log)).isZero();
    purge.purgeExpired();
    assertThat(contents.get(log.storageKey())).isEmpty();
    assertThat(deletions(log)).isEqualTo(1);
  }

  /** The engine refuses writes for a moment after a stall; later tests must not see that. */
  private void awaitWrites() {
    await()
        .atMost(Duration.ofSeconds(60))
        .ignoreExceptions()
        .untilAsserted(() -> {
          contents.put("probe", Content.wrap(new byte[] {1}));
          contents.delete("probe");
        });
  }

  @Test
  @Tag("JOB-006")
  void readsTheScheduleInUtc() {
    SimpleTriggerContext elsewhere =
        new SimpleTriggerContext(
            Clock.fixed(Instant.parse("2027-01-01T00:00:00Z"), ZoneId.of("Asia/Kolkata")));

    assertThat(schedules)
        .flatExtracting(ScheduledTaskHolder::getScheduledTasks)
        .extracting(scheduled -> ((ScheduledTask) scheduled).getTask())
        .filteredOn(task -> task instanceof CronTask cron && LEAP_DAY.equals(cron.getExpression()))
        .singleElement()
        .satisfies(task ->
            assertThat(((CronTask) task).getTrigger().nextExecution(elsewhere))
                .isEqualTo(Instant.parse("2028-02-29T03:17:00Z")));
  }
}
