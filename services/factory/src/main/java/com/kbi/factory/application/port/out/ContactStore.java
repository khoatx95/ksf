package com.kbi.factory.application.port.out;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/** The addresses at which people can be reminded. */
public interface ContactStore {

  /** Keeps the address of the person, replacing an earlier one. */
  void remember(String subject, String email, Instant at);

  /** The addresses known for these people; people without one are left out. */
  List<String> emails(Collection<String> subjects);
}
