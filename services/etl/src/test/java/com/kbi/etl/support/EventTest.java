package com.kbi.etl.support;

import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.kbi.etl.adapter.out.crypto.HmacSignatures;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

/** The whole application with the ingestion of events, Kafka and the schema registry. */
@TestPropertySource(
    properties = {
      "etl.features.event-ingestion=true",
      "etl.features.orchestrator=false",
      "etl.sources.allowed-hosts=localhost",
      "etl.ingestion.topic-interval=1s",
      "etl.ingestion.subscription-interval=200ms",
      "etl.ingestion.ssl-bundle=stub"
    })
public abstract class EventTest extends ApiTest {

  /** 24 bytes in base64, as the specification asks. */
  protected static final String SIGNING_KEY = "whsec_MfKQ9r8GKYqrTwjUPD8ILPZIo2LaLaSw";

  protected static final String CLIENT_KEY = "client-key-of-the-tests";

  protected final KafkaBroker kafka = KafkaBroker.shared();

  @DynamicPropertySource
  static void events(DynamicPropertyRegistry registry) {
    KafkaBroker.shared().register(registry);
    SchemaRegistryServer.shared().register(registry);
    registry.add("spring.ssl.bundle.pem.stub.truststore.certificate", StubSource::certificate);
  }

  /** Waits for the topics, which the service creates after its start. */
  @BeforeEach
  void topicsAreReady() {
    List<String> topics =
        List.of("etl.raw-orders.v1", "etl.raw-web-clicks.v1", "etl.raw-device-readings.v1");
    await()
        .atMost(Duration.ofSeconds(60))
        .ignoreExceptions()
        .until(() -> kafka.topics().containsAll(topics));
  }

  /** Registers a source of events and its credential, and returns its name. */
  protected String sender(String type, String dataset, String... changes) throws Exception {
    String path = "etl/sources/" + unique("sender");
    VaultServer.shared().put(path, "signing_key=" + SIGNING_KEY, "key=" + CLIENT_KEY);
    List<String> all =
        new ArrayList<>(
            List.of(
                "type",
                "\"" + type + "\"",
                "endpoint",
                "null",
                "schedule",
                "null",
                "dataset",
                "\"" + dataset + "\"",
                "credentialPath",
                "\"" + path + "\""));
    all.addAll(List.of(changes));
    return registered("sender", all.toArray(String[]::new));
  }

  /** A webhook signed with the key at the time. */
  protected ResultActions webhook(String source, String key, Instant sentAt, String id, String body)
      throws Exception {
    String seconds = Long.toString(sentAt.getEpochSecond());
    String signature = "v1," + new HmacSignatures().sign(id + "." + seconds + "." + body, key);
    return mvc.perform(
        post("/v1/events/webhooks/{source}", source)
            .contentType(MediaType.APPLICATION_JSON)
            .header("webhook-id", id)
            .header("webhook-timestamp", seconds)
            .header("webhook-signature", signature)
            .content(body));
  }

  /** A batch of clickstream events with a client key. */
  protected ResultActions batch(String source, String key, String body) throws Exception {
    return mvc.perform(
        post("/v1/events/clickstream/{source}", source)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Api-Key", key)
            .content(body));
  }

  /** An order event. */
  protected static String order(String id, String status) {
    return ("{\"orderId\":\"%s\",\"status\":\"%s\",\"amountCents\":1,"
            + "\"currency\":\"EUR\",\"occurredAt\":\"2026-12-26T09:30:00Z\"}")
        .formatted(id, status);
  }
}
