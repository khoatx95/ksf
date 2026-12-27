package com.kbi.etl.bootstrap.sharing;

import com.kbi.etl.adapter.in.messaging.LiveTopicReader;
import com.kbi.etl.adapter.in.web.controller.LiveBoardController;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.application.service.live.LiveBoards;
import com.kbi.etl.bootstrap.properties.SecurityProperties;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.listener.ConcurrentMessageListenerContainer;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.json.JsonMapper;

/** The live boards and their page, present only with {@code dashboards-and-sharing}. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("etl.features.dashboards-and-sharing")
@EnableConfigurationProperties(SharingProperties.class)
class BoardConfig implements WebMvcConfigurer {

  @Override
  public void addResourceHandlers(ResourceHandlerRegistry registry) {
    registry.addResourceHandler("/boards/*.*").addResourceLocations("classpath:/boards/");
  }

  @Override
  public void addViewControllers(ViewControllerRegistry registry) {
    registry.addViewController("/boards/").setViewName("forward:/boards/index.html");
    registry.addRedirectViewController("/boards", "/boards/");
  }

  @Bean
  static LiveBoards liveBoards(TopicContract contract, Clock clock) {
    return new LiveBoards(contract, clock);
  }

  @Bean
  static LiveBoardController liveBoardController(
      LiveBoards boards, SecurityProperties security, SharingProperties properties) {
    return new LiveBoardController(boards, security.issuer(), properties.boardClientId());
  }

  /** Every container of the service counts for itself, so each one reads all events. */
  @Bean
  static ConcurrentMessageListenerContainer<String, String> liveTopics(
      LiveBoards boards, JsonMapper json, ConsumerFactory<?, ?> kafka) {
    LiveTopicReader reader = new LiveTopicReader(boards, json);
    Map<String, Object> settings = new HashMap<>(kafka.getConfigurationProperties());
    settings.put(
        ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,
        "by_duration:" + Duration.ofMinutes(LiveBoards.MINUTES));
    settings.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed");
    settings.put(ConsumerConfig.ALLOW_AUTO_CREATE_TOPICS_CONFIG, false);
    settings.put(ConsumerConfig.METADATA_MAX_AGE_CONFIG, 30_000);
    ContainerProperties topics = new ContainerProperties(reader.topics().toArray(String[]::new));
    topics.setGroupId("etl-live-" + UUID.randomUUID());
    topics.setMessageListener(reader);
    // Kafka keeps the position, so that an event is not counted again after an outage.
    topics.setAckMode(ContainerProperties.AckMode.BATCH);
    ConcurrentMessageListenerContainer<String, String> container =
        new ConcurrentMessageListenerContainer<>(
            new DefaultKafkaConsumerFactory<>(
                settings, new StringDeserializer(), new StringDeserializer()),
            topics);
    container.setCommonErrorHandler(
        new DefaultErrorHandler(new FixedBackOff(5000, FixedBackOff.UNLIMITED_ATTEMPTS)));
    return container;
  }
}
