package com.kbi.factory.domain.model;

/** A stored design version: which run and spec it belongs to and the digest of its content. */
public record DesignRevision(int version, RunId runId, int specVersion, ContentDigest digest) {}
