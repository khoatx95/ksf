package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import org.jspecify.annotations.Nullable;

/** The branch of a publication and the commits the factory put on it. */
@Embeddable
public record PublishedBranch(
    String repository,
    String branchName,
    int codeVersionNumber,
    @Nullable String confirmedCommit,
    @Nullable String pendingCommit,
    @Nullable String baseCommit) {}
