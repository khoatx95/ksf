package com.kbi.factory.domain.model;

/**
 * What the tests tagged with one rule did to the mutants of the code.
 *
 * @param covered mutants in the code that these tests run
 * @param detected of those, the mutants that made a test fail
 */
public record RuleMutants(String rule, int covered, int detected) {}
