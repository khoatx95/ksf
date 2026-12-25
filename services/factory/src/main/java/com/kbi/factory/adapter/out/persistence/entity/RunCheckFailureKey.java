package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

/** One failure of one check on one commit of a run. */
@Embeddable
public record RunCheckFailureKey(
    UUID runId, String commitSha, String ciCheckName, String ciReference) implements Serializable {}
