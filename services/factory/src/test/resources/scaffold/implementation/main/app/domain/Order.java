package app.domain;

import java.util.UUID;

/** One order. */
public record Order(UUID id, int quantity) {

  /** BR-001: a quantity is positive. */
  public Order {
    if (quantity < 1) {
      throw new IllegalArgumentException("A quantity is positive");
    }
  }
}
