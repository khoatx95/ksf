package com.kbi.etl.bootstrap.lakehouse;

import com.kbi.etl.adapter.in.messaging.RawTopicReader;
import com.kbi.etl.adapter.in.web.controller.TableController;
import com.kbi.etl.adapter.out.client.SparkEngine;
import com.kbi.etl.adapter.out.contract.YamlLakeDesign;
import com.kbi.etl.adapter.out.json.JacksonEventFormats;
import com.kbi.etl.adapter.out.json.JacksonExtractionDocuments;
import com.kbi.etl.adapter.out.json.JsonSchemaColumns;
import com.kbi.etl.adapter.out.metrics.MicrometerLakehouseMetrics;
import com.kbi.etl.adapter.out.persistence.DeltaTables;
import com.kbi.etl.adapter.out.persistence.DuckDbBronzeFiles;
import com.kbi.etl.adapter.out.persistence.DuckDbEngine;
import com.kbi.etl.adapter.out.persistence.QualityStoreAdapter;
import com.kbi.etl.application.port.out.LakeStore;
import com.kbi.etl.application.port.out.QualityStore;
import com.kbi.etl.application.port.out.RecordChecks;
import com.kbi.etl.application.port.out.SchemaStore;
import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.application.port.out.TransformEngine;
import com.kbi.etl.application.service.lakehouse.EventArchiver;
import com.kbi.etl.application.service.lakehouse.TableService;
import com.kbi.etl.application.service.lakehouse.TransformRunner;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.application.service.ports.LoadPorts;
import com.kbi.etl.bootstrap.HttpClients;
import com.kbi.etl.bootstrap.properties.FeatureProperties;
import com.kbi.etl.bootstrap.properties.OrchestratorProperties;
import com.kbi.etl.domain.model.LakeDataset;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.transaction.support.TransactionOperations;
import tools.jackson.databind.json.JsonMapper;

/** The lakehouse of PRD-021. Nothing of it exists without its flag. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("etl.features.lakehouse")
@EnableConfigurationProperties(LakehouseProperties.class)
class LakehouseConfig {

  @Bean
  LakehousePorts lakehousePorts(
      LakeStore lake,
      JsonMapper json,
      Clock clock,
      MeterRegistry registry,
      LakehouseProperties properties,
      QualityStore quality,
      @Value("classpath*:lakehouse/*.yaml") Resource[] design) {
    YamlLakeDesign datasets = new YamlLakeDesign(List.of(design), json);
    return new LakehousePorts(
        lake,
        new DeltaTables(lake, json, clock, properties.workDirectory()),
        datasets,
        new DuckDbBronzeFiles(properties.workDirectory(), properties.memory()),
        new MicrometerLakehouseMetrics(
            registry, datasets.datasets().stream().map(LakeDataset::name).toList()),
        quality);
  }

  @Bean
  QualityStoreAdapter qualityStore(JdbcClient jdbc, TransactionOperations transactions) {
    return new QualityStoreAdapter(jdbc, transactions);
  }

  @Bean
  DuckDbEngine duckDbEngine(LakeStore lake, LakehouseProperties properties) {
    return new DuckDbEngine(lake, properties.workDirectory(), properties.memory());
  }

  @Bean
  @ConditionalOnProperty("etl.lakehouse.spark.url")
  SparkEngine sparkEngine(LakehouseProperties properties, ObservationRegistry observations) {
    return new SparkEngine(
        HttpClients.jobClient(
            Objects.requireNonNull(properties.spark().url()),
            Objects.requireNonNull(properties.spark().password()),
            observations));
  }

  @Bean
  TransformRunner transformRunner(
      LakehousePorts ports,
      LoadPorts inputs,
      TopicContract contract,
      List<TransformEngine> engines,
      Clock clock,
      FeatureProperties features,
      LakehouseProperties properties) {
    Map<String, TransformEngine> byName =
        engines.stream().collect(Collectors.toMap(TransformEngine::name, engine -> engine));
    properties
        .engines()
        .forEach((dataset, engine) -> {
          if (!byName.containsKey(engine)) {
            throw new IllegalStateException(
                "The engine " + engine + " of the dataset " + dataset + " is not configured");
          }
        });
    return new TransformRunner(
        ports,
        inputs,
        contract,
        dataset ->
            Objects.requireNonNull(
                byName.get(properties.engines().getOrDefault(dataset.value(), "transform-worker"))),
        new TransformRunner.Settings(
            OrchestratorProperties.MAX_ATTEMPTS,
            properties.retention(),
            features.dataQuality(),
            clock));
  }

  @Bean
  LoadPorts loadPorts(SourceStore sources, SchemaStore schemas, JsonMapper json) {
    return new LoadPorts(
        sources, schemas, new JacksonExtractionDocuments(json), new JsonSchemaColumns(json));
  }

  @Bean
  RawTopicReader rawTopicReader(
      LakehousePorts ports,
      TopicContract contract,
      RecordChecks checks,
      Clock clock,
      ConsumerFactory<?, ?> kafka,
      LakehouseProperties properties) {
    return new RawTopicReader(
        new EventArchiver(ports, contract, new JacksonEventFormats(), checks, clock),
        kafka.getConfigurationProperties(),
        properties.archiveInterval(),
        properties.archiveSize().toBytes());
  }

  @Bean
  TableController tableController(LakehousePorts ports, AuditPorts audit) {
    TableService service = new TableService(ports, audit);
    return new TableController(service, service);
  }
}
