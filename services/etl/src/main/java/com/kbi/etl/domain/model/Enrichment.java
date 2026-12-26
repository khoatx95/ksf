package com.kbi.etl.domain.model;

/**
 * What a clean event gets from a reference dataset (PRD-019 FR-004).
 *
 * @param dataset the reference dataset
 * @param keyPointer where the event holds the key of the reference record
 * @param field the new field that receives the record
 */
public record Enrichment(DatasetName dataset, String keyPointer, String field) {}
