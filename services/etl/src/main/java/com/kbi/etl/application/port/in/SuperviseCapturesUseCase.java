package com.kbi.etl.application.port.in;

/** Brings the connectors in line with the registered sources and the reviewed captures. */
public interface SuperviseCapturesUseCase {

  /** Looks at every capture; a source that fails does not keep the others from being looked at. */
  void supervise();
}
