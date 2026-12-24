package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

/** One part of the upload of one run. */
@Embeddable
public record CodeUploadPartKey(UUID runId, int partNumber) implements Serializable {}
