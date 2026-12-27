package com.kbi.etl.bootstrap.serving;

import com.kbi.etl.adapter.in.web.controller.DatasetController;
import com.kbi.etl.adapter.in.web.controller.GraphQlController;
import com.kbi.etl.adapter.in.web.graphql.DatasetGraphs;
import com.kbi.etl.adapter.in.web.security.RequestRateInterceptor;
import com.kbi.etl.adapter.out.contract.YamlPublishedCatalog;
import com.kbi.etl.adapter.out.limit.BucketRequestRates;
import com.kbi.etl.adapter.out.metrics.MicrometerServingMetrics;
import com.kbi.etl.adapter.out.persistence.AccessLogAdapter;
import com.kbi.etl.adapter.out.persistence.MartStoreAdapter;
import com.kbi.etl.adapter.out.persistence.PostgresPublishedRows;
import com.kbi.etl.application.port.in.AdmitQueryUseCase;
import com.kbi.etl.application.port.in.ReadDatasetsUseCase;
import com.kbi.etl.application.port.out.ServingMetrics;
import com.kbi.etl.application.service.ports.ServingPorts;
import com.kbi.etl.application.service.serving.DatasetService;
import com.kbi.etl.application.service.serving.QueryGate;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import io.github.bucket4j.TimeMeter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.json.JsonMapper;

/** The data API (PRD-024), present only with {@code etl.features.data-api}. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("etl.features.data-api")
@EnableConfigurationProperties(ServingProperties.class)
class ServingConfig implements WebMvcConfigurer {

  private final ObjectProvider<AdmitQueryUseCase> admit;

  ServingConfig(ObjectProvider<AdmitQueryUseCase> admit) {
    this.admit = admit;
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry
        .addInterceptor(new RequestRateInterceptor(admit.getObject()))
        .addPathPatterns("/v1/datasets/**", "/v1/graphql");
  }

  /**
   * The connections to the warehouse; no bean of the type DataSource, which is the service's own.
   */
  record PublishedDatabase(HikariDataSource pool) implements AutoCloseable {

    @Override
    public void close() {
      pool.close();
    }
  }

  @Bean
  static PublishedDatabase publishedDatabase(ServingProperties properties) {
    HikariConfig config = new HikariConfig();
    config.setPoolName("data-api");
    config.setJdbcUrl(properties.url());
    config.setUsername("etl_api");
    config.setPassword(properties.password());
    config.setReadOnly(true);
    config.setMaximumPoolSize(10);
    config.setConnectionTimeout(2000);
    // The service starts without the warehouse, and answers 503 until it is there.
    config.setInitializationFailTimeout(-1);
    config.addDataSourceProperty("ApplicationName", "etl-data-api");
    config.addDataSourceProperty(
        "options", "-c statement_timeout=" + properties.queryLimit().toMillis());
    return new PublishedDatabase(new HikariDataSource(config));
  }

  @Bean
  static MicrometerServingMetrics servingMetrics(MeterRegistry registry) {
    return new MicrometerServingMetrics(registry);
  }

  @Bean
  static AdmitQueryUseCase queryGate(ServingProperties properties, ServingMetrics metrics) {
    return new QueryGate(
        new BucketRequestRates(TimeMeter.SYSTEM_MILLISECONDS),
        metrics,
        new QueryGate.Limits(
            properties.requestsPerMinute(), properties.maxDepth(), properties.maxCost()));
  }

  @Bean
  static ReadDatasetsUseCase datasetService(
      PublishedDatabase database,
      JdbcClient jdbc,
      TransactionOperations transactions,
      ServingMetrics metrics,
      JsonMapper json,
      Clock clock) {
    return new DatasetService(
        new ServingPorts(
            new YamlPublishedCatalog(new ClassPathResource("datasets.yaml"), json),
            new PostgresPublishedRows(database.pool()),
            new MartStoreAdapter(jdbc, transactions),
            new AccessLogAdapter(jdbc),
            metrics),
        clock);
  }

  @Bean
  static DatasetController datasetController(ReadDatasetsUseCase datasets) {
    return new DatasetController(datasets);
  }

  @Bean
  static GraphQlController graphQlController(
      ReadDatasetsUseCase datasets, AdmitQueryUseCase admit) {
    return new GraphQlController(new DatasetGraphs(datasets, admit));
  }
}
