package com.kbi.sandbox.domain.model;

/**
 * The mutation testing of one rule's tests.
 *
 * @param covered the mutants in the code that the tests tagged with the rule run
 * @param detected how many of those the tests caught
 */
public record RuleMutants(String rule, int covered, int detected) {}
