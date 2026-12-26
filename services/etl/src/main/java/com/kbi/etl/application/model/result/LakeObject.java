package com.kbi.etl.application.model.result;

/** An object that the lake holds. */
public record LakeObject(String key, long bytes, String sha256) {}
