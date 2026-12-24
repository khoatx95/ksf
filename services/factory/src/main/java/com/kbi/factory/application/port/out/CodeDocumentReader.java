package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.CodeChange;
import java.util.Optional;

/** Reads the document that the parts of a change add up to. */
public interface CodeDocumentReader {

  /** The change the document describes; empty when it is not such a document. */
  Optional<CodeChange> read(String document);
}
