package com.kbi.etl.adapter.in.messaging;

import com.kbi.etl.application.model.result.Subscription;
import com.kbi.etl.application.port.in.ReceiveMessageUseCase;
import com.kbi.etl.domain.model.SourceName;
import java.util.HashMap;
import java.util.Map;
import javax.net.ssl.SSLSocketFactory;
import org.eclipse.paho.mqttv5.common.MqttException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/** Keeps one session for each MQTT source that is enabled (PRD-018 FR-003). */
public class MqttSubscriber implements AutoCloseable {

  private static final Logger LOG = LoggerFactory.getLogger(MqttSubscriber.class);

  private final ReceiveMessageUseCase messages;
  private final @Nullable SSLSocketFactory tls;
  private final Map<SourceName, MqttSession> sessions = new HashMap<>();
  private boolean closed;

  /** Trusts the certificates of {@code tls} instead of the public ones, when given. */
  public MqttSubscriber(ReceiveMessageUseCase messages, @Nullable SSLSocketFactory tls) {
    this.messages = messages;
    this.tls = tls;
  }

  /** Opens missing sessions and closes those that nobody wants or that broke. */
  @Scheduled(fixedDelayString = "${etl.ingestion.subscription-interval}")
  public synchronized void refresh() {
    if (closed) {
      return;
    }
    Map<SourceName, Subscription> wanted = new HashMap<>();
    messages
        .subscriptions()
        .forEach(subscription -> wanted.put(subscription.source(), subscription));
    sessions
        .entrySet()
        .removeIf(open -> {
          Subscription subscription = wanted.get(open.getKey());
          if (subscription != null && open.getValue().serves(subscription)) {
            return false;
          }
          open.getValue().close();
          return true;
        });
    wanted.values().stream()
        .filter(subscription -> !sessions.containsKey(subscription.source()))
        .forEach(this::open);
  }

  private void open(Subscription subscription) {
    try {
      sessions.put(subscription.source(), new MqttSession(subscription, messages, tls));
    } catch (MqttException e) {
      LOG.atWarn()
          .addKeyValue("source.name", subscription.source().value())
          .log("a broker cannot be reached: {}", e.getMessage());
    }
  }

  @Override
  public synchronized void close() {
    closed = true;
    sessions.values().forEach(MqttSession::close);
    sessions.clear();
  }
}
