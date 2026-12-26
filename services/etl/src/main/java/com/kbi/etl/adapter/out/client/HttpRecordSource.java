package com.kbi.etl.adapter.out.client;

import com.kbi.etl.application.model.query.SourcePageQuery;
import com.kbi.etl.application.model.result.SourcePage;
import com.kbi.etl.application.model.result.SourceRecord;
import com.kbi.etl.application.port.out.RecordSource;
import com.kbi.etl.application.port.out.SecretStore;
import com.kbi.etl.domain.exception.SecretUnavailableException;
import com.kbi.etl.domain.exception.StepFailedException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads REST and GraphQL sources over HTTPS, within their limits (PRD-017 FR-001, FR-006). */
public final class HttpRecordSource implements RecordSource {

  private static final int MAX_ANSWER_BYTES = 32 * 1024 * 1024;
  private static final int MAX_ATTEMPTS = 3;
  private static final int UNREACHABLE = 0;
  private static final int MAX_PAUSES = 2;

  private final RestClient http;
  private final SourceAccess access;
  private final PageRequests requests;
  private final RecordTree tree;
  private final JsonMapper json;
  private final Clock clock;
  private final Duration retryDelay;
  private final Map<String, RequestPacer> pacers = new ConcurrentHashMap<>();

  /** Reads with the client; {@code retryDelay} is the first pause after a failure. */
  public HttpRecordSource(RestClient http, SecretStore secrets, Clock clock, Duration retryDelay) {
    this.http = http;
    this.access = new SourceAccess(http, secrets, clock);
    // Numbers keep their digits: the lake holds what the source sent.
    this.json =
        JsonMapper.builder().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
    this.requests = new PageRequests(json);
    this.tree = new RecordTree(json);
    this.clock = clock;
    this.retryDelay = retryDelay;
  }

  /** What came back; the body of an unreachable source is the name of the failure. */
  private record Answer(int status, HttpHeaders headers, String body) {

    String problem() {
      return status == UNREACHABLE
          ? "The source cannot be reached: " + body
          : "The source answers " + status;
    }
  }

  @Override
  public SourcePage read(SourcePageQuery query) {
    URI address = requests.address(query);
    Answer answer = ask(query, address);
    JsonNode document = document(query, answer);
    List<SourceRecord> records = tree.records(document, query.settings());
    return new SourcePage(
        records, requests.next(query, address, answer.headers(), document, records.size()));
  }

  private Answer ask(SourcePageQuery query, URI address) {
    try {
      return askUntilAnswered(query, address);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new StepFailedException("The extraction was interrupted", e);
    } catch (SecretUnavailableException e) {
      throw new StepFailedException(
          Objects.requireNonNullElse(e.getMessage(), "The credential cannot be read"), e);
    }
  }

  private JsonNode document(SourcePageQuery query, Answer answer) {
    JsonNode document;
    try {
      document = json.readTree(answer.body());
    } catch (JacksonException e) {
      throw new StepFailedException("The answer is not JSON", e);
    }
    if (query.settings().query() != null && !document.path("errors").isEmpty()) {
      throw new StepFailedException("The source refused the GraphQL query", null);
    }
    return document;
  }

  private Answer askUntilAnswered(SourcePageQuery query, URI address) throws InterruptedException {
    RequestPacer pacer =
        pacers.computeIfAbsent(
            query.source().name().value(),
            name -> new RequestPacer(System::nanoTime, Thread::sleep));
    int failures = 0;
    int pauses = 0;
    while (true) {
      pacer.await(query.settings().requestsPerMinute());
      Answer answer = askOnce(query, address);
      if (answer.status() == HttpStatus.OK.value()) {
        return answer;
      }
      Optional<Duration> pause = RetryAfter.of(answer.status(), answer.headers(), clock.instant());
      if (pause.isPresent()) {
        pauses++;
        pauseOrFail(pacer, pause.get(), pauses);
      } else {
        failures++;
        if (failures == MAX_ATTEMPTS || !canPass(query, answer)) {
          throw new StepFailedException(answer.problem(), null);
        }
        Thread.sleep(retryDelay.multipliedBy(1L << (failures - 1)));
      }
    }
  }

  /** Whether the same request can succeed a moment later. */
  private boolean canPass(SourcePageQuery query, Answer answer) {
    if (answer.status() == HttpStatus.UNAUTHORIZED.value()) {
      access.refused(query.source());
      return true;
    }
    return answer.status() == UNREACHABLE
        || answer.status() >= HttpStatus.INTERNAL_SERVER_ERROR.value();
  }

  private static void pauseOrFail(RequestPacer pacer, Duration pause, int pauses) {
    pacer.pause(pause);
    if (pauses > MAX_PAUSES) {
      throw new StepFailedException("The source keeps asking for pauses", null);
    }
  }

  private Answer askOnce(SourcePageQuery query, URI address) {
    try {
      return exchange(query, address);
    } catch (RestClientException e) {
      return new Answer(UNREACHABLE, HttpHeaders.EMPTY, rootName(e));
    }
  }

  private Answer exchange(SourcePageQuery query, URI address) {
    String body = requests.body(query);
    RestClient.RequestBodySpec request =
        http.method(body == null ? HttpMethod.GET : HttpMethod.POST)
            .uri(address)
            .accept(MediaType.APPLICATION_JSON)
            .headers(
                headers -> access.authorize(headers, query.source(), query.settings().access()));
    if (body != null) {
      request.contentType(MediaType.APPLICATION_JSON).body(body);
    }
    return Objects.requireNonNull(
        request.exchange((sent, response) -> {
          byte[] content = response.getBody().readNBytes(MAX_ANSWER_BYTES + 1);
          if (content.length > MAX_ANSWER_BYTES) {
            throw new StepFailedException("The answer is larger than 32 MiB", null);
          }
          return new Answer(
              response.getStatusCode().value(),
              response.getHeaders(),
              new String(content, StandardCharsets.UTF_8));
        }));
  }

  private static String rootName(Throwable failure) {
    Throwable root = failure;
    while (root.getCause() != null) {
      root = root.getCause();
    }
    return root.getClass().getSimpleName();
  }
}
