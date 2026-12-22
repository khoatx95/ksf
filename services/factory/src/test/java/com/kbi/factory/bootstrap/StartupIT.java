package com.kbi.factory.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.factory.adapter.in.web.controller.ProjectController;
import com.kbi.factory.application.port.in.CreateProjectUseCase;
import com.kbi.factory.application.port.in.GetProjectUseCase;
import com.kbi.factory.application.port.in.ListProjectsUseCase;
import com.kbi.factory.application.port.in.SetProjectMembersUseCase;
import com.kbi.factory.application.port.in.UpdateProjectSettingsUseCase;
import com.kbi.factory.support.ApiTest;
import com.kbi.factory.support.Database;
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
    Object service = context.getBean(CreateProjectUseCase.class);
    assertThat(context.getBean(GetProjectUseCase.class)).isSameAs(service);
    assertThat(context.getBean(ListProjectsUseCase.class)).isSameAs(service);
    assertThat(context.getBean(UpdateProjectSettingsUseCase.class)).isSameAs(service);
    assertThat(context.getBean(SetProjectMembersUseCase.class)).isSameAs(service);
    assertThat(context.getBean(ProjectController.class)).isNotNull();
  }

  @Test
  @Tag("START-004")
  void connectsAsTheDataOnlyRole() throws Exception {
    try (var connection = context.getBean(DataSource.class).getConnection()) {
      assertThat(connection.getMetaData().getUserName()).isEqualTo(Database.RUNTIME);
    }
    assertThat(database.count("select count(*) from flyway_schema_history where success"))
        .isEqualTo(2);
  }
}
