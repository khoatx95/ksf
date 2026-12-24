package com.kbi.factory.bootstrap.console;

import com.kbi.factory.adapter.in.web.controller.ConsoleConfigController;
import com.kbi.factory.adapter.in.web.controller.DecisionController;
import com.kbi.factory.adapter.in.web.controller.PasskeyController;
import com.kbi.factory.adapter.in.web.error.DecisionExceptionHandler;
import com.kbi.factory.adapter.in.web.security.ConsoleCallers;
import com.kbi.factory.application.port.in.ApproveRunUseCase;
import com.kbi.factory.application.port.in.ListPasskeysUseCase;
import com.kbi.factory.application.port.in.RegisterPasskeyUseCase;
import com.kbi.factory.application.port.in.RejectRunUseCase;
import com.kbi.factory.application.port.in.RemovePasskeyUseCase;
import com.kbi.factory.application.port.in.ReviewDesignUseCase;
import com.kbi.factory.application.port.in.StartDecisionUseCase;
import com.kbi.factory.application.port.in.StartPasskeyRegistrationUseCase;
import com.kbi.factory.bootstrap.properties.SecurityProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** The console's own API and its files (PRD-006). */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("factory.features.console")
class ConsoleWebConfig {

  @Bean
  ConsoleCallers consoleCallers(ConsoleProperties console) {
    return new ConsoleCallers(console.clientId());
  }

  @Bean
  PasskeyController passkeyController(
      ListPasskeysUseCase list,
      StartPasskeyRegistrationUseCase start,
      RegisterPasskeyUseCase register,
      RemovePasskeyUseCase remove,
      ConsoleCallers callers) {
    return new PasskeyController(list, start, register, remove, callers);
  }

  @Bean
  DecisionController decisionController(
      ReviewDesignUseCase review,
      StartDecisionUseCase start,
      ApproveRunUseCase approve,
      RejectRunUseCase reject,
      ConsoleCallers callers) {
    return new DecisionController(review, start, approve, reject, callers);
  }

  @Bean
  ConsoleConfigController consoleConfigController(
      SecurityProperties security, ConsoleProperties console) {
    return new ConsoleConfigController(security.issuer(), console.clientId());
  }

  @Bean
  DecisionExceptionHandler decisionExceptionHandler() {
    return new DecisionExceptionHandler();
  }

  /** The built console, which the image build puts on the class path. */
  @Bean
  WebMvcConfigurer consoleFiles() {
    return new WebMvcConfigurer() {
      @Override
      public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/console/**").addResourceLocations("classpath:/console/");
      }

      @Override
      public void addViewControllers(ViewControllerRegistry registry) {
        registry.addRedirectViewController("/console", "/console/");
        registry.addViewController("/console/").setViewName("forward:/console/index.html");
      }
    };
  }
}
