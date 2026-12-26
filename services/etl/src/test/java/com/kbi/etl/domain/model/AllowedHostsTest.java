package com.kbi.etl.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Which hosts the operator's list allows. */
class AllowedHostsTest {

  private final AllowedHosts allowed = new AllowedHosts(List.of("API.example.com", "*.test.org"));

  @Test
  void namesExactHostsInAnyCase() {
    assertThat(allowed.names("api.EXAMPLE.com")).isTrue();
    assertThat(allowed.names("x.api.example.com")).isFalse();
    assertThat(allowed.names("a.test.org")).isFalse();
  }

  @Test
  void wildcardsCoverOnlyHostsBelowTheDomain() {
    assertThat(allowed.covers("a.test.org")).isTrue();
    assertThat(allowed.covers("a.b.test.org")).isTrue();
    assertThat(allowed.covers("test.org")).isFalse();
    assertThat(allowed.covers(".test.org")).isFalse();
    assertThat(allowed.covers("eviltest.org")).isFalse();
    assertThat(allowed.covers("api.example.com")).isFalse();
  }
}
