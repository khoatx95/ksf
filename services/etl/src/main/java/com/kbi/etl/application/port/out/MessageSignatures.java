package com.kbi.etl.application.port.out;

/** Signs texts as Standard Webhooks define it. */
public interface MessageSignatures {

  /**
   * The signature of the text, in base64.
   *
   * @param key the key in base64, with or without the prefix {@code whsec_}
   * @throws IllegalArgumentException if the key is no base64
   */
  String sign(String text, String key);
}
