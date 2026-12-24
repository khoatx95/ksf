package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.DesignRevision;

/** A design version with its content and the spec it designs. */
public record DesignSnapshot(DesignRevision revision, String spec, DesignDocument design) {}
