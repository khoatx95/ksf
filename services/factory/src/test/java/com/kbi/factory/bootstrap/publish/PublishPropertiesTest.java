package com.kbi.factory.bootstrap.publish;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.entry;

import com.kbi.factory.domain.model.ProjectName;
import com.kbi.factory.domain.model.RepositoryName;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PublishPropertiesTest {

  @Test
  void readsOneRepositoryForEachProject() {
    assertThat(properties(List.of("Order desk = acme/orders", "billing=acme/billing")).mapping())
        .containsOnly(
            entry(new ProjectName("Order desk"), new RepositoryName("acme", "orders")),
            entry(new ProjectName("billing"), new RepositoryName("acme", "billing")));
  }

  /** PRD-012 FR-006: no two projects share a repository. */
  @ParameterizedTest
  @ValueSource(strings = {"orders", "orders=acme/a,orders=acme/b", "orders=acme/a,billing=acme/a"})
  void refusesWhatDoesNotNameOneRepositoryForOneProject(String entries) {
    PublishProperties properties = properties(List.of(entries.split(",", -1)));

    assertThatIllegalStateException().isThrownBy(properties::mapping);
  }

  private static PublishProperties properties(List<String> repositories) {
    return new PublishProperties(URI.create("https://api.github.com"), "1", "key", repositories);
  }
}
