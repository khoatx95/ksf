package com.kbi.etl.domain.model;

/** How a source hands out its records page by page. */
public enum Pagination {
  /** Everything in one answer. */
  NONE,
  /** The {@code Link} header names the next page. */
  LINK,
  /** The request names how many records to skip. */
  OFFSET,
  /** The answer carries a value that the next request sends back. */
  CURSOR
}
