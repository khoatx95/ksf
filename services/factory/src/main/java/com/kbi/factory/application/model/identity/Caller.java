package com.kbi.factory.application.model.identity;

/** The authenticated person behind a request. */
public record Caller(String subject) {}
