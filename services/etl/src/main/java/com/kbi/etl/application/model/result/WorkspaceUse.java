package com.kbi.etl.application.model.result;

/**
 * What the workspace of an analyst takes.
 *
 * @param isClosed whether the analyst cannot write, because it is too large
 */
public record WorkspaceUse(String analyst, long bytes, boolean isClosed) {}
