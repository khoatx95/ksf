package com.kbi.factory.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Which tests a Java source declares (PRD-010 FR-004). */
class TestInventoryTest {

  private static final String PATH = "src/test/java/app/domain/OrderTest.java";

  @Test
  void findsTheTestMethodsOfEveryKindAndNestingLevel() {
    String source =
        """
        package app.domain;

        class OrderTest {
          private final Order order = new Order(1);

          @Test
          @Tag("rule")
          void rejectsZero() {
            assertThatThrownBy(() -> { new Order(0); }).isInstanceOf(RuntimeException.class);
          }

          @org.junit.jupiter.api.Test public void qualified() {}

          @ParameterizedTest(name = "{0}")
          @ValueSource(ints = {1, 2})
          void acceptsPositive(int quantity) throws Exception {}

          @RepeatedTest(3)
          void BR001_repeats() {}

          @Nested
          class Totals {
            @Test
            void rejectsZero() {}
          }

          void helper() {}
        }
        """;

    assertThat(TestInventory.of(PATH, source))
        .containsExactlyInAnyOrder(
            "app.domain.OrderTest#rejectsZero",
            "app.domain.OrderTest#qualified",
            "app.domain.OrderTest#acceptsPositive",
            "app.domain.OrderTest#BR001_repeats",
            "app.domain.OrderTest$Totals#rejectsZero");
  }

  @Test
  void doesNotCountTestsThatDoNotRun() {
    String source =
        """
        class OrderTest {
          // @Test void commented() {}
          /* @Test void blockCommented() {} */
          String text = "@Test void quoted() {}";

          @Disabled("later")
          @Test
          void disabled() {}

          @Test
          @EnabledOnOs(OS.WINDOWS)
          void conditional() {}

          @Disabled
          @Nested
          class Off {
            @Test
            void inside() {}
          }

          @Test
          void runs() {
            char quote = '"';
          }
        }
        """;

    assertThat(TestInventory.of(PATH, source)).containsExactly("app.domain.OrderTest#runs");
  }

  @Test
  void looksOnlyAtJavaTestSources() {
    String source = "class A { @Test void a() {} }";

    assertThat(TestInventory.of("src/main/java/app/A.java", source)).isEmpty();
    assertThat(TestInventory.of("src/test/resources/A.java", source)).isEmpty();
    assertThat(TestInventory.of("src/test/java/A.java", source)).containsExactly("A#a");
  }
}
