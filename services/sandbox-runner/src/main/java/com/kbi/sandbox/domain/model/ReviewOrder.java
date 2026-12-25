package com.kbi.sandbox.domain.model;

import java.util.List;
import java.util.regex.Pattern;

/**
 * What a review of built code asks for (PRD-010): the numbered rules whose tagged tests are to be
 * mutation tested.
 */
public record ReviewOrder(List<String> rules) {

  private static final Pattern RULE = Pattern.compile("BR-[0-9]{3,9}");
  private static final int MOST_RULES = 200;

  /** Refuses anything that is not a rule number: the runner puts them in a command. */
  public ReviewOrder {
    if (rules.size() > MOST_RULES
        || !rules.stream().allMatch(rule -> RULE.matcher(rule).matches())) {
      throw new IllegalArgumentException("Not a list of rule numbers");
    }
    rules = List.copyOf(rules);
  }
}
