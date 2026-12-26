package com.kbi.etl.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.etl.adapter.in.web.controller.SourceController;
import com.kbi.etl.application.port.in.ChangeSourceUseCase;
import com.kbi.etl.application.port.in.ListSourcesUseCase;
import com.kbi.etl.application.port.in.RegisterSourceUseCase;
import com.kbi.etl.support.ApiTest;
import com.kbi.etl.support.Database;
import javax.sql.DataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

/** The application starts with every part wired and its database reachable. */
class StartupIT extends ApiTest {

  @Autowired private ApplicationContext context;

  @Test
  @Tag("START-001")
  @Tag("START-002")
  @Tag("START-003")
  void wiresOneServiceForEveryUseCase() {
    Object service = context.getBean(RegisterSourceUseCase.class);
    assertThat(context.getBean(ChangeSourceUseCase.class)).isSameAs(service);
    assertThat(context.getBean(ListSourcesUseCase.class)).isSameAs(service);
    assertThat(context.getBean(SourceController.class)).isNotNull();
  }

  @Test
  @Tag("START-004")
  void connectsAsTheDataOnlyRole() throws Exception {
    try (var connection = context.getBean(DataSource.class).getConnection()) {
      assertThat(connection.getMetaData().getUserName()).isEqualTo(Database.RUNTIME);
    }
    assertThat(database.count("select count(*) from flyway_schema_history where not success"))
        .isZero();
  }
}
