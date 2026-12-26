package com.kbi.etl.application.model.identity;

import com.kbi.etl.domain.exception.OperationNotPermittedException;
import com.kbi.etl.domain.model.Role;
import java.util.Set;

/** The authenticated person or machine client behind a request, with its roles. */
public record Caller(String subject, Set<Role> roles) {

  public static final int MAX_SUBJECT_LENGTH = 255;

  /** Copies the roles. */
  public Caller {
    roles = Set.copyOf(roles);
  }

  /** Refuses the operation unless one of the caller's roles includes the needed one. */
  public void require(Role needed) {
    if (roles.stream().noneMatch(role -> role.includes(needed))) {
      throw new OperationNotPermittedException();
    }
  }
}
