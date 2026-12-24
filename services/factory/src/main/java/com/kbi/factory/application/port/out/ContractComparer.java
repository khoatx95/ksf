package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.BreakingChange;
import java.util.List;

/** Compares API contracts. */
public interface ContractComparer {

  /** What a client of the earlier contract can no longer rely on with the later one. */
  List<BreakingChange> breakingChanges(String earlier, String later);
}
