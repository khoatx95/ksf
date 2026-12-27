package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.Share;
import java.util.List;

/** The reviewed files of the shares. */
public interface ShareFiles {

  /** All of them. */
  List<Share> shares();
}
