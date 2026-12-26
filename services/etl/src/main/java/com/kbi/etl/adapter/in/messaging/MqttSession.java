package com.kbi.etl.adapter.in.messaging;

import com.kbi.etl.application.model.result.Subscription;
import com.kbi.etl.application.port.in.ReceiveMessageUseCase;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import javax.net.ssl.SSLSocketFactory;
import org.eclipse.paho.mqttv5.client.IMqttToken;
import org.eclipse.paho.mqttv5.client.MqttCallback;
import org.eclipse.paho.mqttv5.client.MqttClient;
import org.eclipse.paho.mqttv5.client.MqttConnectionOptions;
import org.eclipse.paho.mqttv5.client.MqttDisconnectResponse;
import org.eclipse.paho.mqttv5.client.persist.MemoryPersistence;
import org.eclipse.paho.mqttv5.common.MqttException;
import org.eclipse.paho.mqttv5.common.MqttMessage;
import org.eclipse.paho.mqttv5.common.MqttSubscription;
import org.eclipse.paho.mqttv5.common.packet.MqttProperties;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** One connection to the broker of a source. A message is acknowledged once it is durable. */
final class MqttSession implements MqttCallback, AutoCloseable {

  private static final Logger LOG = LoggerFactory.getLogger(MqttSession.class);

  private static final int AT_LEAST_ONCE = 1;
  private static final int MAX_MESSAGE = 1024 * 1024;

  /** How long the broker keeps messages while the service is away. */
  private static final Duration KEPT = Duration.ofDays(3);

  private static final int TIMEOUT_SECONDS = 10;

  /** The messages that wait at most in this service, not acknowledged. */
  private static final int IN_FLIGHT = 100;

  private final Subscription subscription;
  private final ReceiveMessageUseCase messages;
  private final MqttClient client;
  private volatile boolean failed;

  /** Connects and subscribes. */
  MqttSession(
      Subscription subscription, ReceiveMessageUseCase messages, @Nullable SSLSocketFactory tls)
      throws MqttException {
    this.subscription = subscription;
    this.messages = messages;
    URI endpoint = subscription.endpoint();
    int port = endpoint.getPort() < 0 ? 8883 : endpoint.getPort();
    // The same name each time, so the broker sends what was missed or not acknowledged.
    this.client =
        new MqttClient(
            "ssl://" + endpoint.getHost() + ":" + port,
            "etl-" + subscription.source().value(),
            new MemoryPersistence());
    client.setManualAcks(true);
    client.setTimeToWait(Duration.ofSeconds(TIMEOUT_SECONDS).toMillis());
    client.setCallback(this);
    try {
      client.connect(options(tls));
      client.subscribe(
          new MqttSubscription[] {new MqttSubscription(subscription.topicFilter(), AT_LEAST_ONCE)});
    } catch (MqttException e) {
      close();
      throw e;
    }
  }

  private MqttConnectionOptions options(@Nullable SSLSocketFactory tls) {
    MqttConnectionOptions options = new MqttConnectionOptions();
    options.setCleanStart(false);
    options.setSessionExpiryInterval(KEPT.toSeconds());
    options.setReceiveMaximum(IN_FLIGHT);
    options.setAutomaticReconnect(false);
    options.setConnectionTimeout(TIMEOUT_SECONDS);
    options.setUserName(subscription.username());
    options.setPassword(subscription.password().getBytes(StandardCharsets.UTF_8));
    if (tls != null) {
      options.setSocketFactory(tls);
    }
    return options;
  }

  /** Whether the session still serves the subscription. */
  boolean serves(Subscription wanted) {
    return !failed && client.isConnected() && subscription.version().equals(wanted.version());
  }

  /**
   * Stores a message, then acknowledges it. After a failure the session takes nothing more, so no
   * later message overtakes this one; the broker sends all of them again to the next session.
   */
  @Override
  public void messageArrived(String topic, MqttMessage message) throws MqttException {
    if (failed) {
      return;
    }
    String body = text(message.getPayload());
    try {
      if (body != null) {
        messages.receive(subscription.source(), body);
      }
    } catch (RuntimeException e) {
      failed = true;
      LOG.atWarn()
          .addKeyValue("source.name", subscription.source().value())
          .log("a message was not stored and stays with its broker: {}", e.getMessage());
      return;
    }
    client.messageArrivedComplete(message.getId(), message.getQos());
  }

  /** The text of a message; none for one that could never be stored, however often it comes. */
  private @Nullable String text(byte[] payload) {
    if (payload.length > MAX_MESSAGE) {
      messages.refuse(subscription.source(), "too_large");
      return null;
    }
    try {
      return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(payload)).toString();
    } catch (CharacterCodingException e) {
      messages.refuse(subscription.source(), "invalid");
      return null;
    }
  }

  @Override
  public void disconnected(MqttDisconnectResponse response) {
    LOG.atWarn()
        .addKeyValue("source.name", subscription.source().value())
        .log("the connection to a broker ended: {}", response.getReasonString());
  }

  @Override
  public void mqttErrorOccurred(MqttException failure) {
    LOG.atWarn()
        .addKeyValue("source.name", subscription.source().value())
        .log("a broker reported a failure: {}", failure.getMessage());
  }

  @Override
  public void deliveryComplete(IMqttToken token) {
    // Nothing is published.
  }

  @Override
  public void connectComplete(boolean reconnect, String server) {
    LOG.atInfo()
        .addKeyValue("source.name", subscription.source().value())
        .log("connected to a broker");
  }

  @Override
  public void authPacketArrived(int reason, MqttProperties properties) {
    // No enhanced authentication is used.
  }

  /** Lets the message under way finish, then leaves; the broker keeps the session. */
  @Override
  public void close() {
    try {
      if (client.isConnected()) {
        client.disconnect(Duration.ofSeconds(TIMEOUT_SECONDS).toMillis());
      }
      client.close();
    } catch (MqttException e) {
      LOG.info("A connection to a broker did not end cleanly: {}", e.getMessage());
    }
  }
}
