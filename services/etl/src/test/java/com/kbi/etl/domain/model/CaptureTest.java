package com.kbi.etl.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.etl.domain.exception.InvalidSourceException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CaptureTest {

  private static final DatasetName CUSTOMERS = new DatasetName("customers");

  private static CapturedData table(
      String name, Map<String, Classification> columns, String... masked) {
    return new CapturedData(name, CUSTOMERS, columns, Set.of(masked));
  }

  private static void refused(SourceType type, CapturedData... data) {
    assertThatThrownBy(() -> new Capture(new SourceName("shop"), type, List.of(data)))
        .isInstanceOf(InvalidSourceException.class);
  }

  @Test
  void leavesRestrictedColumnsOutUnlessTheyAreMasked() {
    CapturedData customers =
        table(
            "public.customers",
            Map.of(
                "id", Classification.INTERNAL,
                "email", Classification.RESTRICTED,
                "ssn", Classification.RESTRICTED),
            "email");
    assertThat(customers.captured()).containsExactly("email", "id");
  }

  @Test
  void refusesNamesThatAreMoreThanOne() {
    Map<String, Classification> columns = Map.of("id", Classification.INTERNAL);
    refused(SourceType.POSTGRESQL, table("public.*", columns));
    refused(SourceType.POSTGRESQL, table("customers", columns));
    refused(SourceType.MYSQL, table("shop.a|b", columns));
    refused(SourceType.POSTGRESQL, table("public.a", Map.of("i.*", Classification.INTERNAL)));
    refused(SourceType.PARTNER_KAFKA, table("acme.*", Map.of()));
    refused(SourceType.PARTNER_KAFKA, table("acme.orders", columns));
  }

  @Test
  void refusesFilesThatListNothing() {
    refused(SourceType.POSTGRESQL);
    refused(SourceType.POSTGRESQL, table("public.a", Map.of()));
    refused(SourceType.POSTGRESQL, table("public.a", Map.of("id", Classification.RESTRICTED)));
    refused(SourceType.POSTGRESQL, table("public.a", Map.of("id", Classification.INTERNAL), "no"));
  }

  @Test
  void namesTheSlotAsPostgresAllows() {
    Capture capture =
        new Capture(
            new SourceName("shop-db"),
            SourceType.POSTGRESQL,
            List.of(table("public.a", Map.of("id", Classification.INTERNAL))));
    assertThat(capture.slot()).isEqualTo("etl_shop_db");
  }
}
