package com.kbi.etl.adapter.out.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.etl.application.model.result.PublishedDataset;
import com.kbi.etl.application.service.sharing.ShareRules;
import com.kbi.etl.domain.model.Share;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import tools.jackson.databind.json.JsonMapper;

/** The review of the shares that CI makes (PRD-026 AC-004). */
class ReviewedSharesTest {

  private static final String VALID =
      """
      recipient: partner
      datasets: [orders-by-day]
      purpose: Reports.
      owner: "@me"
      starts-on: 2026-01-01
      ends-on: 2026-12-31
      """;

  private final JsonMapper json = new JsonMapper();

  private List<PublishedDataset> published() {
    return new YamlPublishedCatalog(new ClassPathResource("datasets.yaml"), json).datasets();
  }

  private void check(List<Resource> files) {
    List<Share> shares = new YamlShares(files, json).shares();
    assertThat(shares).hasSameSizeAs(files);
    shares.forEach(share -> ShareRules.check(share, published()));
  }

  private void check(String text) {
    check(
        List.of(
            new ByteArrayResource(text.getBytes(StandardCharsets.UTF_8)) {
              @Override
              public String getFilename() {
                return "orders.yaml";
              }
            }));
  }

  @Test
  @DisplayName("AC-004: every share of the repository keeps the rules")
  void acceptsShares() throws IOException {
    check(
        List.of(new PathMatchingResourcePatternResolver().getResources("classpath:shares/*.yaml")));
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "orders-by-day         | customer-changes | restricted column",
        "orders-by-day         | no-such-one      | not published",
        "[orders-by-day]       | []               | names its datasets",
        "ends-on: 2026-12-31   | ''               | ends-on",
        "ends-on: 2026-12-31   | ends-on: 2027-01-02 | 365 days",
        "Reports.              | ''               | purpose"
      })
  @DisplayName("AC-004: a share with a restricted column or without a near end is refused")
  void refusesShare(String present, String instead, String reason) {
    check(VALID);
    assertThat(VALID).contains(present);

    assertThatThrownBy(() -> check(VALID.replace(present, instead))).hasMessageContaining(reason);
  }
}
