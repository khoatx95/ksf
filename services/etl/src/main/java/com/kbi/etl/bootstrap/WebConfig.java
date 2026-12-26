package com.kbi.etl.bootstrap;

import com.kbi.etl.adapter.in.web.error.ApiExceptionHandler;
import com.kbi.etl.adapter.in.web.error.DomainExceptionHandler;
import com.kbi.etl.adapter.in.web.error.EventExceptionHandler;
import com.kbi.etl.adapter.in.web.error.NullCharacterAdvice;
import com.kbi.etl.adapter.in.web.error.ProblemWriter;
import com.kbi.etl.adapter.in.web.filter.RequestSizeLimitFilter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** What every HTTP endpoint shares: problem details and the limit on request bodies. */
@Configuration(proxyBeanMethods = false)
class WebConfig {

  /** No request of the management API comes near this size. */
  private static final int MAX_REQUEST_BYTES = 128 * 1024;

  /** One webhook, batch of events or corrected event (PRD-018 NFR-003). */
  private static final int MAX_EVENT_BYTES = 1024 * 1024;

  @Bean
  ApiExceptionHandler apiExceptionHandler() {
    return new ApiExceptionHandler();
  }

  @Bean
  DomainExceptionHandler domainExceptionHandler() {
    return new DomainExceptionHandler();
  }

  @Bean
  EventExceptionHandler eventExceptionHandler() {
    return new EventExceptionHandler();
  }

  @Bean
  NullCharacterAdvice nullCharacterAdvice() {
    return new NullCharacterAdvice();
  }

  @Bean
  ProblemWriter problemWriter(JsonMapper mapper) {
    return new ProblemWriter(mapper);
  }

  /** Runs after the security chain, so only authenticated bodies are read. */
  @Bean
  FilterRegistrationBean<RequestSizeLimitFilter> requestSizeLimit(ProblemWriter writer) {
    return new FilterRegistrationBean<>(
        new RequestSizeLimitFilter(
            request ->
                request.getRequestURI().startsWith("/v1/events/")
                        || request.getRequestURI().startsWith("/v1/dead-letters/")
                    ? MAX_EVENT_BYTES
                    : MAX_REQUEST_BYTES,
            writer));
  }
}
