package com.kbi.etl.adapter.in.web.error;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

/**
 * Refuses bodies with a null character in a text: PostgreSQL stores none, neither in text nor in
 * JSON, and no field of the API has a use for one.
 */
@RestControllerAdvice
public class NullCharacterAdvice extends RequestBodyAdviceAdapter {

  /** The escape itself, not an escaped backslash before {@code u0000}. */
  private static final Pattern ESCAPED_NULL = Pattern.compile("(?<!\\\\)(?:\\\\\\\\)*+\\\\u0000");

  @Override
  public boolean supports(
      MethodParameter parameter, Type target, Class<? extends HttpMessageConverter<?>> converter) {
    // Events are kept as they are, and not in PostgreSQL.
    return target != byte[].class;
  }

  @Override
  public HttpInputMessage beforeBodyRead(
      HttpInputMessage message,
      MethodParameter parameter,
      Type target,
      Class<? extends HttpMessageConverter<?>> converter)
      throws IOException {
    // The filter before the controllers limits the size.
    byte[] body = message.getBody().readAllBytes();
    if (ESCAPED_NULL.matcher(new String(body, StandardCharsets.ISO_8859_1)).find()) {
      throw new HttpMessageNotReadableException("A text holds a null character", message);
    }
    return new Buffered(message.getHeaders(), body);
  }

  private record Buffered(HttpHeaders headers, InputStream content) implements HttpInputMessage {

    Buffered(HttpHeaders headers, byte[] body) {
      this(headers, new ByteArrayInputStream(body));
    }

    @Override
    public InputStream getBody() {
      return content;
    }

    @Override
    public HttpHeaders getHeaders() {
      return headers;
    }
  }
}
