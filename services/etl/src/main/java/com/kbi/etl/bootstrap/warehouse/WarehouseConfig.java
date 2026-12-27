package com.kbi.etl.bootstrap.warehouse;

import com.kbi.etl.adapter.in.messaging.CleanTopicReader;
import com.kbi.etl.adapter.in.scheduling.WarehouseWatcher;
import com.kbi.etl.adapter.out.client.DbtClient;
import com.kbi.etl.adapter.out.metrics.MicrometerWarehouseMetrics;
import com.kbi.etl.adapter.out.persistence.GoldExport;
import com.kbi.etl.adapter.out.persistence.MartStoreAdapter;
import com.kbi.etl.adapter.out.persistence.PostgresWarehouse;
import com.kbi.etl.adapter.out.persistence.PostgresWarehouseCleaner;
import com.kbi.etl.adapter.out.persistence.WarehouseSetup;
import com.kbi.etl.application.port.out.LakeStore;
import com.kbi.etl.application.port.out.MartStore;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.application.service.deletion.WarehouseKeeper;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.application.service.ports.WarehousePorts;
import com.kbi.etl.application.service.warehouse.CleanEventLoader;
import com.kbi.etl.application.service.warehouse.MartRunner;
import com.kbi.etl.application.service.warehouse.WarehouseWatch;
import com.kbi.etl.bootstrap.HttpClients;
import com.kbi.etl.bootstrap.lakehouse.LakehouseProperties;
import com.kbi.etl.bootstrap.properties.FeatureProperties;
import com.kbi.etl.bootstrap.quality.QualityProperties;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.listener.ConcurrentMessageListenerContainer;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.databind.json.JsonMapper;

/** The warehouse and its marts (PRD-022), present only with {@code etl.features.warehouse}. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("etl.features.warehouse")
@EnableConfigurationProperties(WarehouseProperties.class)
class WarehouseConfig {

  /**
   * The connections to the warehouse; no bean of the type DataSource, which is the service's own.
   */
  record WarehouseDatabase(HikariDataSource pool) implements AutoCloseable {

    @Override
    public void close() {
      pool.close();
    }
  }

  @Bean
  WarehouseDatabase warehouseDatabase(WarehouseProperties properties) {
    WarehouseProperties.Passwords passwords = properties.passwords();
    WarehouseSetup.prepare(
        properties.url(),
        properties.owner(),
        passwords.owner(),
        Map.of(
            "etl_sink",
            passwords.sink(),
            "etl_dbt",
            passwords.dbt(),
            "etl_reader",
            passwords.reader(),
            "etl_api",
            passwords.api(),
            "etl_dashboards",
            passwords.dashboards()));
    HikariConfig config = new HikariConfig();
    config.setPoolName("warehouse");
    config.setJdbcUrl(properties.url());
    config.setUsername("etl_sink");
    config.setPassword(passwords.sink());
    config.setMaximumPoolSize(4);
    config.setConnectionTimeout(5000);
    config.addDataSourceProperty("reWriteBatchedInserts", "true");
    config.addDataSourceProperty("ApplicationName", "etl");
    return new WarehouseDatabase(new HikariDataSource(config));
  }

  @Bean
  WarehousePorts warehousePorts(
      WarehouseDatabase database,
      WarehouseProperties properties,
      LakehouseProperties lakehouse,
      LakeStore lake,
      MartStore marts,
      MeterRegistry registry,
      ObservationRegistry observations) {
    return new WarehousePorts(
        new PostgresWarehouse(
            database.pool(), new GoldExport(lake, lakehouse.workDirectory(), lakehouse.memory())),
        new DbtClient(
            HttpClients.jobClient(
                properties.dbt().url(), properties.dbt().password(), observations)),
        marts,
        new MicrometerWarehouseMetrics(registry));
  }

  @Bean
  MartStoreAdapter martStore(JdbcClient jdbc, TransactionOperations transactions) {
    return new MartStoreAdapter(jdbc, transactions);
  }

  @Bean
  MartRunner martRunner(
      WarehousePorts ports, LakehousePorts lakehouse, FeatureProperties features, Clock clock) {
    return new MartRunner(
        ports,
        lakehouse.tables(),
        lakehouse.design(),
        lakehouse.quality(),
        new MartRunner.Settings(features.dataQuality(), clock));
  }

  /** After the lake, whose gold tables it copies. */
  @Bean
  @Order(3)
  @ConditionalOnBooleanProperty("etl.features.data-quality")
  WarehouseKeeper warehouseKeeper(
      WarehouseDatabase database,
      MartStore marts,
      LakehousePorts lakehouse,
      QualityProperties properties) {
    return new WarehouseKeeper(
        new PostgresWarehouseCleaner(database.pool()),
        marts,
        lakehouse.design(),
        properties.retention());
  }

  @Bean
  WarehouseWatcher warehouseWatcher(
      WarehousePorts ports, WarehouseProperties properties, Clock clock) {
    return new WarehouseWatcher(
        new WarehouseWatch(
            ports,
            new WarehouseWatch.Limits(properties.diskLimit().toBytes(), properties.queryLimit()),
            clock));
  }

  @Bean
  ConcurrentMessageListenerContainer<String, String> cleanTopics(
      WarehousePorts ports,
      TopicContract contract,
      JsonMapper json,
      ConsumerFactory<?, ?> kafka,
      Clock clock) {
    CleanTopicReader reader =
        new CleanTopicReader(new CleanEventLoader(ports, contract, clock), json);
    Map<String, Object> settings = new HashMap<>(kafka.getConfigurationProperties());
    settings.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
    settings.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed");
    settings.put(ConsumerConfig.ALLOW_AUTO_CREATE_TOPICS_CONFIG, false);
    // A topic that is created later is noticed within this time.
    settings.put(ConsumerConfig.METADATA_MAX_AGE_CONFIG, 30_000);
    ContainerProperties topics = new ContainerProperties(reader.topics().toArray(String[]::new));
    topics.setGroupId("etl-warehouse");
    // Else the mark at the end of a transaction would count as an event that nobody took.
    topics.setFixTxOffsets(true);
    topics.setMessageListener(reader);
    topics.setAckMode(ContainerProperties.AckMode.BATCH);
    ConcurrentMessageListenerContainer<String, String> container =
        new ConcurrentMessageListenerContainer<>(
            new DefaultKafkaConsumerFactory<>(
                settings, new StringDeserializer(), new StringDeserializer()),
            topics);
    // Nothing is left out: the same events are tried again until the warehouse takes them.
    container.setCommonErrorHandler(
        new DefaultErrorHandler(new FixedBackOff(5000, FixedBackOff.UNLIMITED_ATTEMPTS)));
    return container;
  }
}
