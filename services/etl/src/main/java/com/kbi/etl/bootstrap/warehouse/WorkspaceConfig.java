package com.kbi.etl.bootstrap.warehouse;

import com.kbi.etl.adapter.in.scheduling.WorkspaceWatcher;
import com.kbi.etl.adapter.out.metrics.MicrometerWorkspaceMetrics;
import com.kbi.etl.adapter.out.persistence.PostgresWorkspaces;
import com.kbi.etl.application.port.out.Workspaces;
import com.kbi.etl.application.service.deletion.WorkspaceKeeper;
import com.kbi.etl.application.service.sharing.WorkspaceWatch;
import com.kbi.etl.bootstrap.quality.QualityProperties;
import com.kbi.etl.bootstrap.sharing.SharingProperties;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * The workspaces of the analysts (PRD-026 FR-004), part of the warehouse. With {@code
 * dashboards-and-sharing} off, nobody can sign in to one; what they hold is still deleted in time.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("etl.features.warehouse")
@EnableConfigurationProperties(SharingProperties.class)
class WorkspaceConfig {

  /** After the migrations, which the connections to the warehouse wait for. */
  @Bean
  Workspaces workspaces(
      WarehouseConfig.WarehouseDatabase database,
      WarehouseProperties warehouse,
      SharingProperties sharing,
      @Value("${etl.features.dashboards-and-sharing}") boolean isOn) {
    PostgresWorkspaces.open(
        new DriverManagerDataSource(
            warehouse.url(), warehouse.owner(), warehouse.passwords().owner()),
        isOn ? sharing.analysts() : List.of());
    return new PostgresWorkspaces(database.pool());
  }

  @Bean
  WorkspaceWatcher workspaceWatcher(
      Workspaces workspaces, SharingProperties sharing, MeterRegistry registry) {
    return new WorkspaceWatcher(
        new WorkspaceWatch(
            workspaces,
            new MicrometerWorkspaceMetrics(registry),
            sharing.workspaceLimit().toBytes()));
  }

  /** After the warehouse, from which the tables were copied. */
  @Bean
  @Order(4)
  @ConditionalOnBooleanProperty("etl.features.data-quality")
  WorkspaceKeeper workspaceKeeper(Workspaces workspaces, QualityProperties properties) {
    return new WorkspaceKeeper(workspaces, properties.retention());
  }
}
