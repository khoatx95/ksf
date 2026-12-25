package com.kbi.factory.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.factory.domain.exception.InvalidMembershipException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ProjectTest {

  private final Project project =
      Project.create(ProjectId.random(), new ProjectName("Billing"), false, "ann");

  private static Member member(String subject, ProjectRole role) {
    return new Member(subject, Set.of(role));
  }

  @Test
  void makesTheCreatorItsAdministrator() {
    assertThat(project.members()).containsExactly(member("ann", ProjectRole.ADMINISTRATOR));
    assertThat(project.version()).isZero();
  }

  @Test
  void keepsAtLeastOneAdministrator() {
    assertThatThrownBy(() -> project.withMembers(List.of(member("bob", ProjectRole.DEVELOPER))))
        .isInstanceOf(InvalidMembershipException.class);
  }

  @Test
  void listsEachMemberOnce() {
    Member ann = member("ann", ProjectRole.ADMINISTRATOR);
    assertThatThrownBy(() -> project.withMembers(List.of(ann, member("ann", ProjectRole.APPROVER))))
        .isInstanceOf(InvalidMembershipException.class);
  }

  @Test
  void hasAtMostOneHundredMembers() {
    List<Member> members = new ArrayList<>();
    for (int i = 0; i < Project.MAX_MEMBERS; i++) {
      members.add(member("admin-" + i, ProjectRole.ADMINISTRATOR));
    }
    assertThat(project.withMembers(members).members()).hasSize(100);
    members.add(member("one-more", ProjectRole.DEVELOPER));
    assertThatThrownBy(() -> project.withMembers(members))
        .isInstanceOf(InvalidMembershipException.class);
  }

  @Test
  void refusesMembersWithoutSubjectOrRole() {
    assertThatThrownBy(() -> member(" ", ProjectRole.DEVELOPER))
        .isInstanceOf(InvalidMembershipException.class);
    assertThatThrownBy(() -> member("s".repeat(256), ProjectRole.DEVELOPER))
        .isInstanceOf(InvalidMembershipException.class);
    assertThatThrownBy(() -> member("bo\0b", ProjectRole.DEVELOPER))
        .isInstanceOf(InvalidMembershipException.class);
    assertThatThrownBy(() -> new Member("bob", Set.of()))
        .isInstanceOf(InvalidMembershipException.class);
  }

  @Test
  void acceptsOnlyUsableNames() {
    assertThat(new ProjectName("Thanh toán 2.0").value()).isEqualTo("Thanh toán 2.0");
    assertThat(new ProjectName("x").value()).isEqualTo("x");
    for (String name : List.of("", " x", "x ", "a/b", "x".repeat(101))) {
      assertThatThrownBy(() -> new ProjectName(name))
          .as(name)
          .isInstanceOf(IllegalArgumentException.class);
    }
  }
}
