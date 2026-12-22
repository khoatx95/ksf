package com.kbi.factory.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.factory.domain.exception.ContentExpiredException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** The retention rules of PRD-002 NFR-003. */
class ArtifactTest {

  private static final Instant STORED = Instant.parse("2026-01-01T00:00:00Z");

  private static Artifact artifact(ArtifactKind kind) {
    return Artifact.stored(
        ArtifactId.random(),
        ProjectId.random(),
        kind,
        new ContentDigest("a".repeat(64)),
        1,
        STORED);
  }

  private static Instant after(Instant start, int days) {
    return start.plus(Duration.ofDays(days));
  }

  @Test
  void buildLogExpiresNinetyDaysAfterItIsStored() {
    Artifact log = artifact(ArtifactKind.BUILD_LOG);

    assertThat(log.expiresAt()).contains(after(STORED, 90));
    assertThat(log.isExpired(after(STORED, 90).minusSeconds(1))).isFalse();
    assertThat(log.isExpired(after(STORED, 90))).isTrue();
  }

  @Test
  void currentCodeNeverExpires() {
    Artifact code = artifact(ArtifactKind.CODE);

    assertThat(code.expiresAt()).isEmpty();
    assertThat(code.isExpired(after(STORED, 10_000))).isFalse();
    assertThat(code.nameByApproval(STORED).expiresAt()).isEmpty();
  }

  @Test
  void supersededCodeExpiresNinetyDaysLaterOrAfterYearWhenApproved() {
    Instant superseded = after(STORED, 5);
    Artifact code = artifact(ArtifactKind.CODE).supersede(superseded);

    assertThat(code.expiresAt()).contains(after(superseded, 90));
    assertThat(code.supersede(after(STORED, 50))).isSameAs(code);
    assertThat(code.nameByApproval(after(superseded, 1)).expiresAt())
        .contains(after(superseded, 365));
  }

  @Test
  void approvalCannotReviveExpiredCode() {
    Artifact code = artifact(ArtifactKind.CODE).supersede(STORED);

    assertThatThrownBy(() -> code.nameByApproval(after(STORED, 90)))
        .isInstanceOf(ContentExpiredException.class);
  }

  @Test
  void onlyCodeIsSupersededOrNamed() {
    Artifact log = artifact(ArtifactKind.BUILD_LOG);

    assertThatThrownBy(() -> log.supersede(STORED)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> log.nameByApproval(STORED)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void keyIsScopedByProject() {
    Artifact code = artifact(ArtifactKind.CODE);

    assertThat(code.storageKey())
        .isEqualTo("projects/" + code.projectId().value() + "/artifacts/" + code.id().value());
  }

  @Test
  void contentNeverShowsItsBytes() {
    Content content = Content.wrap("secret".getBytes(StandardCharsets.UTF_8));

    assertThat(content.toString()).isEqualTo("Content[6 bytes]");
    assertThat(content).isEqualTo(Content.wrap(content.toByteArray()));
  }
}
