package com.kbi.factory.domain.model;

import com.kbi.factory.domain.exception.InvalidMembershipException;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A project with its members. It keeps at least one administrator, lists each member once and has
 * at most {@value #MAX_MEMBERS} members. The version detects concurrent changes.
 */
public record Project(
    ProjectId id,
    ProjectName name,
    boolean requiresSecondApprover,
    List<Member> members,
    long version) {

  /** The most members one project may have. */
  public static final int MAX_MEMBERS = 100;

  /** Refuses members that would break a rule of the project. */
  public Project {
    if (members.size() > MAX_MEMBERS) {
      throw new InvalidMembershipException("A project has at most " + MAX_MEMBERS + " members");
    }
    if (members.stream().map(Member::subject).distinct().count() != members.size()) {
      throw new InvalidMembershipException("A project lists each member once");
    }
    if (members.stream().noneMatch(Member::isAdministrator)) {
      throw new InvalidMembershipException("A project needs at least one administrator");
    }
    members = members.stream().sorted(Comparator.comparing(Member::subject)).toList();
  }

  /** A new project whose creator is its first administrator (DEC-016). */
  public static Project create(
      ProjectId id, ProjectName name, boolean requiresSecondApprover, String creatorSubject) {
    Member creator = new Member(creatorSubject, Set.of(ProjectRole.ADMINISTRATOR));
    return new Project(id, name, requiresSecondApprover, List.of(creator), 0);
  }

  /** How many different people have to approve a version (PRD-006 FR-006). */
  public int requiredApprovals() {
    return requiresSecondApprover ? 2 : 1;
  }

  /** The members who may approve. */
  public Set<String> approvers() {
    return members.stream()
        .filter(Member::isApprover)
        .map(Member::subject)
        .collect(Collectors.toUnmodifiableSet());
  }

  /** The member with this subject, if they belong to the project. */
  public Optional<Member> member(String subject) {
    return members.stream().filter(member -> member.subject().equals(subject)).findFirst();
  }

  /** This project with other members. */
  public Project withMembers(List<Member> replacement) {
    return new Project(id, name, requiresSecondApprover, replacement, version);
  }

  /** This project with the setting changed. */
  public Project withRequiresSecondApprover(boolean required) {
    return new Project(id, name, required, members, version);
  }

  /** This project at another version. */
  public Project withVersion(long next) {
    return new Project(id, name, requiresSecondApprover, members, next);
  }
}
