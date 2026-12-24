package com.kbi.factory.domain.model;

/** A change that can break a client of the previous version, and where it is. */
public record BreakingChange(String location, String description) {}
