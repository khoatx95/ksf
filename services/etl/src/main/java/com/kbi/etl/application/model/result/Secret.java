package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.exception.SecretUnavailableException;
import java.time.Instant;
import java.util.Map;

/** The fields of one credential and its version in Vault. Its text form hides the values. */
public record Secret(Map<String, String> fields, int version, Instant readAt) {

  /** Copies the fields. */
  public Secret {
    fields = Map.copyOf(fields);
  }

  /** The field, or a failure that names only the field. */
  public String field(String name) {
    String value = fields.get(name);
    if (value == null) {
      throw new SecretUnavailableException("The credential has no field " + name, null);
    }
    return value;
  }

  @Override
  public String toString() {
    return "Secret[version=" + version + "]";
  }
}
