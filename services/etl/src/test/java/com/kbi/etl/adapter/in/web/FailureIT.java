package com.kbi.etl.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.support.ApiTest;
import com.kbi.etl.support.Contract;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** Unexpected failures reveal nothing. */
class FailureIT extends ApiTest {

  @Test
  @Tag("ERR-003")
  @Tag("ERR-004")
  @Tag("ERR-006")
  @Tag("CONFIG-05")
  void hidesDatabaseFailures() throws Exception {
    String name = registered("orders");
    // The row breaks a rule of the domain, as after a faulty manual change.
    database.execute(
        "update source_version set dataset_name = 'NOT VALID' where source_name = '" + name + "'");
    database.execute("alter table audit_event add constraint ck_test check (id is null) not valid");
    try {
      MvcResult failed =
          register(admin(), unique("orders"), definition())
              .andExpect(status().isInternalServerError())
              .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
              .andReturn();
      assertThat(Contract.violations(failed)).isEmpty();
      assertThat(failed.getResponse().getContentAsString())
          .doesNotContain("ck_test", "audit_event", "Exception", "\tat ");
    } finally {
      database.execute("alter table audit_event drop constraint ck_test");
      database.execute(
          "update source_version set dataset_name = 'x' where source_name = '" + name + "'");
    }
  }
}
