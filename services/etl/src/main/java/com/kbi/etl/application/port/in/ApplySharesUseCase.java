package com.kbi.etl.application.port.in;

/** Gives recipients the rights of their shares, and takes them away. */
public interface ApplySharesUseCase {

  /** Compares the shares with the rights and mends the difference. */
  void apply();
}
