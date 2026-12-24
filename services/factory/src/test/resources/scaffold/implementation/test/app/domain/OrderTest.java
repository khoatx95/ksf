package app.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class OrderTest {

  @Test
  @Tag("BR-001")
  void refusesQuantitiesBelowOne() {
    UUID id = UUID.randomUUID();

    assertThrows(IllegalArgumentException.class, () -> new Order(id, 0));
    assertEquals(1, new Order(id, 1).quantity());
  }
}
