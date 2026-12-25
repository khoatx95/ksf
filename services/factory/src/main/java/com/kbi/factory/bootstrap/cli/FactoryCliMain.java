package com.kbi.factory.bootstrap.cli;

import com.kbi.factory.adapter.in.cli.FactoryCli;
import java.util.Arrays;

/** The main class of the command line's jar. It exits with the command's code. */
public final class FactoryCliMain {

  private FactoryCliMain() {}

  /** Runs one command: 0 when done, 1 when refused and 2 when misused. */
  public static void main(String[] args) {
    System.exit(new FactoryCli(System.getenv(), System.out, System.err).run(Arrays.asList(args)));
  }
}
