package com.kbi.etl.application.model.result;

import org.jspecify.annotations.Nullable;

/**
 * One record of a source, already without the personal data that its source registers.
 *
 * @param json the record on one line
 * @param marker when it changed, for a source that tells
 * @param fingerprint tells records with other content apart
 */
public record SourceRecord(String json, @Nullable String marker, String fingerprint) {}
