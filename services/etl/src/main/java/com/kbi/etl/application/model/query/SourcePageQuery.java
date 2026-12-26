package com.kbi.etl.application.model.query;

import com.kbi.etl.domain.model.ExtractionSettings;
import com.kbi.etl.domain.model.Source;
import org.jspecify.annotations.Nullable;

/**
 * Asks a source for one page.
 *
 * @param partition the part of the source to read; absent when it is read as a whole
 * @param since the change to read from; absent to read everything
 * @param position the next position of the page before; absent for the first page
 */
public record SourcePageQuery(
    Source source,
    ExtractionSettings settings,
    @Nullable String partition,
    @Nullable String since,
    @Nullable String position) {}
