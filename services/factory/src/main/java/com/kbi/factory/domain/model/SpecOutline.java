package com.kbi.factory.domain.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The parts of a spec the factory reasons about: what names each thing, and what is open. */
public record SpecOutline(
    List<String> entityNames,
    List<String> ruleIds,
    List<String> useCaseNames,
    List<OpenQuestion> openQuestions) {

  /** Keeps its own copies. */
  public SpecOutline {
    entityNames = List.copyOf(entityNames);
    ruleIds = List.copyOf(ruleIds);
    useCaseNames = List.copyOf(useCaseNames);
    openQuestions = List.copyOf(openQuestions);
  }

  /** The names used twice, which would make a citation ambiguous. */
  public List<SubmissionError> problems() {
    List<SubmissionError> problems = new ArrayList<>();
    repeated(entityNames, "spec#/entities", "name", problems);
    repeated(ruleIds, "spec#/rules", "id", problems);
    repeated(useCaseNames, "spec#/useCases", "name", problems);
    return problems;
  }

  /** The questions nobody answered yet. */
  public List<String> unansweredQuestions() {
    return openQuestions.stream()
        .filter(OpenQuestion::isUnanswered)
        .map(OpenQuestion::question)
        .toList();
  }

  private static void repeated(
      List<String> names, String list, String field, List<SubmissionError> problems) {
    Set<String> seen = new HashSet<>();
    for (int index = 0; index < names.size(); index++) {
      String name = names.get(index);
      if (!seen.add(name.strip().toLowerCase(Locale.ROOT))) {
        problems.add(
            new SubmissionError(
                list + "/" + index + "/" + field, "\"" + name + "\" is used more than once"));
      }
    }
  }
}
