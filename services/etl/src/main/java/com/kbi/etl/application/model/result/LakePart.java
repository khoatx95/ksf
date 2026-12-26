package com.kbi.etl.application.model.result;

/** One file of a run and how many records it holds. */
public record LakePart(String name, int records, long bytes, String sha256) {}
