package com.kbi.etl.bootstrap.quality;

import com.kbi.etl.adapter.in.scheduling.DeletionScheduler;
import com.kbi.etl.adapter.in.web.controller.ErasureController;
import com.kbi.etl.adapter.out.contract.YamlStores;
import com.kbi.etl.adapter.out.messaging.AdminClientAccess;
import com.kbi.etl.adapter.out.messaging.KafkaTopicCleaner;
import com.kbi.etl.adapter.out.metrics.MicrometerDeletionMetrics;
import com.kbi.etl.adapter.out.persistence.AuditRows;
import com.kbi.etl.adapter.out.persistence.DuckDbEngine;
import com.kbi.etl.adapter.out.persistence.ErasureStoreAdapter;
import com.kbi.etl.application.port.out.ErasureStore;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.application.service.deletion.DatabaseKeeper;
import com.kbi.etl.application.service.deletion.DeletionService;
import com.kbi.etl.application.service.deletion.ErasureService;
import com.kbi.etl.application.service.deletion.LakeTableKeeper;
import com.kbi.etl.application.service.deletion.RawFileKeeper;
import com.kbi.etl.application.service.deletion.StoreKeeper;
import com.kbi.etl.application.service.deletion.TopicKeeper;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.application.service.ports.LoadPorts;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

/** Deletes from every store (PRD-023), present only with {@code etl.features.data-quality}. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("etl.features.data-quality")
class DeletionConfig {

  @Bean
  ErasureStoreAdapter erasureStore(
      JdbcClient jdbc, TransactionOperations transactions, AuditRows audit) {
    return new ErasureStoreAdapter(jdbc, transactions, audit);
  }

  @Bean
  ErasureController erasureController(
      ErasureStore requests, LakehousePorts lakehouse, AuditPorts audit) {
    return new ErasureController(new ErasureService(requests, lakehouse.design(), audit));
  }

  @Bean
  @Order(1)
  RawFileKeeper rawFileKeeper(
      LakehousePorts lakehouse, LoadPorts inputs, QualityProperties properties) {
    return new RawFileKeeper(lakehouse, inputs, properties.retention());
  }

  @Bean
  @Order(2)
  LakeTableKeeper lakeTableKeeper(
      LakehousePorts lakehouse, DuckDbEngine engine, QualityProperties properties) {
    return new LakeTableKeeper(lakehouse, engine, properties.retention());
  }

  @Bean
  @Order(5)
  TopicKeeper topicKeeper(
      AdminClientAccess kafka, TopicContract contract, LakehousePorts lakehouse) {
    return new TopicKeeper(new KafkaTopicCleaner(kafka), contract, lakehouse.design());
  }

  @Bean
  @Order(6)
  DatabaseKeeper databaseKeeper(ErasureStore requests) {
    return new DatabaseKeeper(requests);
  }

  /**
   * Every store of {@code stores.yaml} needs a job here, or the service does not start (FR-008).
   */
  @Bean
  DeletionScheduler deletionScheduler(
      @Value("classpath:stores.yaml") Resource stores,
      Environment environment,
      List<StoreKeeper> keepers,
      ErasureStore requests,
      MeterRegistry registry,
      AuditPorts audit,
      QualityProperties properties) {
    return new DeletionScheduler(
        new DeletionService(
            YamlStores.declared(
                stores,
                feature ->
                    environment.getProperty("etl.features." + feature, Boolean.class, false)),
            keepers,
            requests,
            new MicrometerDeletionMetrics(registry),
            audit,
            new DeletionService.Settings(properties.isDeleting(), properties.searchInterval())));
  }
}
