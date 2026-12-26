package com.kbi.etl.bootstrap;

import com.kbi.etl.adapter.out.calendar.CronCalendar;
import com.kbi.etl.adapter.out.metrics.MicrometerRunMetrics;
import com.kbi.etl.adapter.out.persistence.AuditRows;
import com.kbi.etl.adapter.out.persistence.CursorStoreAdapter;
import com.kbi.etl.adapter.out.persistence.JobStoreAdapter;
import com.kbi.etl.adapter.out.persistence.RunQueueAdapter;
import com.kbi.etl.adapter.out.persistence.RunStoreAdapter;
import com.kbi.etl.adapter.out.persistence.ScheduleStoreAdapter;
import com.kbi.etl.application.port.out.CursorStore;
import com.kbi.etl.application.port.out.JobStore;
import com.kbi.etl.application.port.out.RunQueue;
import com.kbi.etl.application.port.out.RunStore;
import com.kbi.etl.application.port.out.ScheduleStore;
import com.kbi.etl.application.service.ports.RunPorts;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Where jobs, runs and cursors are kept. */
@Configuration(proxyBeanMethods = false)
class RunStoreConfig {

  @Bean
  JobStoreAdapter jobStore(
      JdbcClient jdbc, TransactionTemplate transactions, AuditRows audit, JsonMapper json) {
    return new JobStoreAdapter(jdbc, transactions, audit, json);
  }

  @Bean
  RunStoreAdapter runStore(JdbcClient jdbc, TransactionTemplate transactions, AuditRows audit) {
    return new RunStoreAdapter(jdbc, transactions, audit);
  }

  @Bean
  RunQueueAdapter runQueue(JdbcClient jdbc, TransactionTemplate transactions) {
    return new RunQueueAdapter(jdbc, transactions);
  }

  @Bean
  ScheduleStoreAdapter scheduleStore(JdbcClient jdbc) {
    return new ScheduleStoreAdapter(jdbc);
  }

  @Bean
  CursorStoreAdapter cursorStore(
      JdbcClient jdbc, TransactionTemplate transactions, AuditRows audit) {
    return new CursorStoreAdapter(jdbc, transactions, audit);
  }

  @Bean
  RunPorts runPorts(
      JobStore jobs,
      RunStore runs,
      RunQueue queue,
      ScheduleStore schedules,
      CursorStore cursors,
      MeterRegistry registry) {
    return new RunPorts(
        jobs,
        runs,
        queue,
        schedules,
        cursors,
        new CronCalendar(),
        new MicrometerRunMetrics(registry));
  }
}
