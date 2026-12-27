package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.DatasetName;
import java.util.Set;

/** The rights of recipients at the sign-on provider. */
public interface RecipientAccess {

  /** Lets the client read these datasets and no other ones; false when there is no such client. */
  boolean allow(String client, Set<DatasetName> datasets);
}
