package com.kbi.etl.bootstrap;

import com.kbi.etl.adapter.out.contract.AsyncApiTopics;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

/** The contract of the topics, which the registry and the ingestion read. */
@Configuration(proxyBeanMethods = false)
class ContractConfig {

  @Bean
  AsyncApiTopics topicContract(JsonMapper json) {
    return new AsyncApiTopics(new ClassPathResource("contract/asyncapi.yaml"), json);
  }
}
