package com.kbi.factory.domain.model;

/** A file of a project, with its path from the project's root. */
public record SourceFile(String path, String text) {}
