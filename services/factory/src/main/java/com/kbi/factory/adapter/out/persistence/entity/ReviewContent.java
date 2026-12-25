package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;

/** The content columns of {@code code_review}, each a JSON list. */
@Embeddable
public class ReviewContent {

  private String findings;
  private String rules;
  private String deletedTests;

  /** For JPA, which fills the fields after construction. */
  protected ReviewContent() {
    this("", "", "");
  }

  /** The lists of one review. */
  public ReviewContent(String findings, String rules, String deletedTests) {
    this.findings = findings;
    this.rules = rules;
    this.deletedTests = deletedTests;
  }

  public String getFindings() {
    return findings;
  }

  public String getRules() {
    return rules;
  }

  public String getDeletedTests() {
    return deletedTests;
  }
}
