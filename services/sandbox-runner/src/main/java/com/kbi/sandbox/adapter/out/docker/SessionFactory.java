package com.kbi.sandbox.adapter.out.docker;

/** Makes the session of one build; bootstrap supplies it, as it constructs what is managed. */
@FunctionalInterface
public interface SessionFactory {

  /** The session of the build whose resources carry the name. */
  DockerSession named(String name);
}
