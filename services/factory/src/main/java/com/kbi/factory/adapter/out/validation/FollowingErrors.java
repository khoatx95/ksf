package com.kbi.factory.adapter.out.validation;

import com.networknt.schema.Error;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Leaves out the meta-schema errors that only follow from another one: a part that failed counts as
 * not evaluated, and an object that may also be a reference reports the missing {@code $ref}.
 */
final class FollowingErrors {

  private FollowingErrors() {}

  static List<Error> without(List<Error> errors) {
    Set<String> faulty = faultyParts(errors);
    return errors.stream().filter(error -> !follows(error, faulty)).toList();
  }

  /** Every part with an error of its own in it, found once: a contract may have thousands. */
  private static Set<String> faultyParts(List<Error> errors) {
    Set<String> faulty = new HashSet<>();
    for (Error error : errors) {
      if (isUnevaluated(error) || "$ref".equals(error.getProperty())) {
        continue;
      }
      String part = error.getInstanceLocation().toString();
      while (faulty.add(part) && !part.isEmpty()) {
        part = part.substring(0, Math.max(0, part.lastIndexOf('/')));
      }
    }
    return faulty;
  }

  private static boolean follows(Error error, Set<String> faulty) {
    String at = error.getInstanceLocation().toString();
    if (isUnevaluated(error)) {
      return faulty.contains(
          at + "/" + OpenApiContractCheck.escaped(String.valueOf(error.getProperty())));
    }
    return "required".equals(error.getKeyword())
        && "$ref".equals(error.getProperty())
        && faulty.contains(at);
  }

  private static boolean isUnevaluated(Error error) {
    return "unevaluatedProperties".equals(error.getKeyword());
  }
}
