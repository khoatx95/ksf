package com.kbi.etl.adapter.in.web.dto.request;

import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** Where the job continues from; the beginning when absent. */
public record ResetCursorRequest(@Size(min = 1, max = 4000) @Nullable String position) {}
