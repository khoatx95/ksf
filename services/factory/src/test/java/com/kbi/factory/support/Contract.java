package com.kbi.factory.support;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.model.Request;
import com.atlassian.oai.validator.model.SimpleRequest;
import com.atlassian.oai.validator.model.SimpleResponse;
import com.atlassian.oai.validator.report.ValidationReport;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.test.web.servlet.MvcResult;

/** Checks an exchange against api/openapi.yaml. */
public final class Contract {

  private static final OpenApiInteractionValidator VALIDATOR =
      OpenApiInteractionValidator.createForSpecificationUrl("api/openapi.yaml").build();

  private Contract() {}

  /** The ways the request and response break the contract; empty when they conform. */
  public static List<String> violations(MvcResult result) throws UnsupportedEncodingException {
    var request = result.getRequest();
    var method = Request.Method.valueOf(request.getMethod());
    SimpleRequest.Builder sent =
        new SimpleRequest.Builder(method, Objects.requireNonNull(request.getRequestURI()));
    request
        .getHeaderNames()
        .asIterator()
        .forEachRemaining(name -> sent.withHeader(name, request.getHeader(name)));
    request.getParameterMap().forEach((name, values) -> sent.withQueryParam(name, values));
    byte[] requestBody = request.getContentAsByteArray();
    if (requestBody != null && requestBody.length > 0) {
      sent.withBody(new String(requestBody, StandardCharsets.UTF_8));
    }
    var errors = new ArrayList<>(VALIDATOR.validateRequest(sent.build()).getMessages());
    errors.addAll(responseMessages(result, method));
    return errors.stream().map(message -> message.getKey() + ": " + message.getMessage()).toList();
  }

  /** The ways the response alone breaks the contract, for requests that are invalid on purpose. */
  public static List<String> responseViolations(MvcResult result)
      throws UnsupportedEncodingException {
    var method = Request.Method.valueOf(result.getRequest().getMethod());
    return responseMessages(result, method).stream()
        .map(message -> message.getKey() + ": " + message.getMessage())
        .toList();
  }

  private static List<ValidationReport.Message> responseMessages(
      MvcResult result, Request.Method method) throws UnsupportedEncodingException {
    var response = result.getResponse();
    SimpleResponse.Builder received = new SimpleResponse.Builder(response.getStatus());
    response.getHeaderNames().forEach(name -> received.withHeader(name, response.getHeaders(name)));
    String body = response.getContentAsString(StandardCharsets.UTF_8);
    if (!body.isEmpty()) {
      received.withBody(body);
    }
    return VALIDATOR
        .validateResponse(
            Objects.requireNonNull(result.getRequest().getRequestURI()), method, received.build())
        .getMessages();
  }
}
