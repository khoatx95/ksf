package com.kbi.factory.application.model.result;

/** A file of a project that an agent may read, with its text. */
public record ProjectFile(String path, String mediaType, String text) {}
