package com.kbi.sandbox.domain.model;

/** Which scan found something. */
public enum FindingKind {
  /** A credential written into a file. */
  SECRET,
  /** A defect the security rules name. */
  SECURITY
}
