package com.kbi.factory.domain.model;

/**
 * One thing wrong with a submission (PRD-005 FR-003). The location names the part, such as {@code
 * spec#/rules/0/id} or {@code db/migration/V1__init.sql:3:10}.
 */
public record SubmissionError(String location, String message) {}
