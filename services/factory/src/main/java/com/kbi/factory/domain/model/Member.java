package com.kbi.factory.domain.model;

import com.kbi.factory.domain.exception.InvalidMembershipException;
import java.util.Set;

/** A person in a project, identified by the subject of their single sign-on token (DEC-016). */
public record Member(String subject, Set<ProjectRole> roles) {

  /** The longest subject the factory accepts. */
  public static final int MAX_SUBJECT_LENGTH = 255;

  /** Refuses a member without a usable subject or without roles. */
  public Member {
    if (subject.isBlank() || subject.length() > MAX_SUBJECT_LENGTH) {
      throw new InvalidMembershipException("A member needs a subject of 1 to 255 characters");
    }
    if (subject.indexOf('\0') >= 0) {
      throw new InvalidMembershipException("A member's subject cannot hold the NUL character");
    }
    if (roles.isEmpty()) {
      throw new InvalidMembershipException("A member needs at least one role");
    }
    roles = Set.copyOf(roles);
  }

  /** Whether this member administers the project. */
  public boolean isAdministrator() {
    return roles.contains(ProjectRole.ADMINISTRATOR);
  }

  /** Whether this member develops the project, and so may submit its inputs. */
  public boolean isDeveloper() {
    return roles.contains(ProjectRole.DEVELOPER);
  }

  /** Whether this member decides on what a run waits for. */
  public boolean isApprover() {
    return roles.contains(ProjectRole.APPROVER);
  }
}
