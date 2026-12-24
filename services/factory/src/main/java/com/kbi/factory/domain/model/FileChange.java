package com.kbi.factory.domain.model;

import org.jspecify.annotations.Nullable;

/** What a code version did to one file: its new content, or null when it deleted the file. */
public record FileChange(String path, @Nullable String text) {}
