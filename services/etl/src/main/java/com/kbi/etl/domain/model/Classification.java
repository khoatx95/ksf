package com.kbi.etl.domain.model;

/** How sensitive the data of a source is. */
public enum Classification {
  PUBLIC,
  INTERNAL,
  CONFIDENTIAL,
  RESTRICTED
}
