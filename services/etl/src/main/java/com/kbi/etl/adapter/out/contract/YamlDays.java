package com.kbi.etl.adapter.out.contract;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import tools.jackson.databind.JsonNode;

/** Days in the YAML files of the service. */
final class YamlDays {

  private YamlDays() {}

  /** The day of the value, which YAML gives as midnight in UTC unless it is in quotes. */
  static LocalDate day(JsonNode value) {
    String text = value.asString();
    return text.length() == 10
        ? LocalDate.parse(text)
        : LocalDate.ofInstant(Instant.parse(text), ZoneOffset.UTC);
  }
}
