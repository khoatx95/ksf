package com.kbi.etl.adapter.in.connect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import org.apache.kafka.common.config.ConfigException;
import org.apache.kafka.connect.data.Schema;
import org.apache.kafka.connect.data.SchemaBuilder;
import org.apache.kafka.connect.data.Struct;
import org.apache.kafka.connect.source.SourceRecord;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RawEventsTest {

  private static final Schema KEY =
      SchemaBuilder.struct().field("id", Schema.INT64_SCHEMA).field("no", Schema.STRING_SCHEMA);
  private static final Schema POSTGRES = SchemaBuilder.struct().field("lsn", Schema.INT64_SCHEMA);
  private static final Schema MYSQL =
      SchemaBuilder.struct()
          .field("file", Schema.STRING_SCHEMA)
          .field("pos", Schema.INT64_SCHEMA)
          .field("row", Schema.INT32_SCHEMA);

  private final RawEvents transformation = new RawEvents();

  @BeforeEach
  void configure() {
    transformation.configure(
        Map.of("source", "shop", "topics", "in.orders=etl.raw-orders.v1,ticks=etl.raw-ticks.v1"));
  }

  private static SourceRecord read(String topic, @Nullable Object key, @Nullable Object value) {
    return new SourceRecord(
        Map.of("partition", 3), Map.of("offset", 42L), topic, 3, null, key, null, value);
  }

  private static byte[] bytes(String text) {
    return text.getBytes(StandardCharsets.UTF_8);
  }

  private SourceRecord transformed(SourceRecord event) {
    return Objects.requireNonNull(transformation.apply(event));
  }

  private static String header(SourceRecord event, String name) {
    return new String((byte[]) event.headers().lastWithName(name).value(), StandardCharsets.UTF_8);
  }

  private static Struct change(Schema place, Struct source) {
    Schema envelope =
        SchemaBuilder.struct().field("op", Schema.STRING_SCHEMA).field("source", place).build();
    return new Struct(envelope).put("op", "u").put("source", source);
  }

  @Test
  void namesTheTopicAndTheSource() {
    SourceRecord event = transformed(read("in.orders", bytes("o-1"), bytes("{}")));

    assertThat(event.topic()).isEqualTo("etl.raw-orders.v1");
    assertThat(event.kafkaPartition()).isNull();
    assertThat(event.key()).isEqualTo(bytes("o-1"));
    assertThat(event.value()).isEqualTo(bytes("{}"));
    assertThat(header(event, "source")).isEqualTo("shop");
    assertThat(Instant.parse(header(event, "received-at")))
        .isBetween(Instant.now().minus(Duration.ofMinutes(1)), Instant.now());
  }

  @Test
  void identifiesAnEventOfPartnerByItsPlace() {
    assertThat(header(transformed(read("in.orders", null, bytes("{}"))), "event-id"))
        .isEqualTo("3-42");
    assertThat(transformed(read("in.orders", null, bytes("{}"))).key()).isEqualTo(bytes("3-42"));
  }

  @Test
  void keepsOnlyTheEventIdOfPartner() {
    SourceRecord sent = read("in.orders", bytes("o-1"), bytes("{}"));
    sent.headers().addBytes("event-id", bytes("e-7"));
    sent.headers().addBytes("source", bytes("someone-else"));
    sent.headers().addBytes("received-at", bytes("1970-01-01T00:00:00Z"));
    sent.headers().addBytes("other", bytes("x"));

    SourceRecord event = transformed(sent);

    assertThat(header(event, "event-id")).isEqualTo("e-7");
    assertThat(header(event, "source")).isEqualTo("shop");
    assertThat(header(event, "received-at")).doesNotStartWith("1970");
    assertThat(event.headers()).hasSize(3);
  }

  @Test
  void identifiesChangeByItsPlaceInTheLog() {
    Struct key = new Struct(KEY).put("id", 17L).put("no", "a");
    Struct postgres = change(POSTGRES, new Struct(POSTGRES).put("lsn", 99L));
    Struct mysql =
        change(MYSQL, new Struct(MYSQL).put("file", "bin.1").put("pos", 5L).put("row", 2));

    SourceRecord event = transformed(read("in.orders", key, postgres));

    assertThat(event.key()).isEqualTo(bytes("17/a"));
    assertThat(header(event, "event-id")).isEqualTo("99-u-17/a");
    assertThat(header(transformed(read("in.orders", key, mysql)), "event-id"))
        .isEqualTo("bin.1:5:2-u-17/a");
  }

  @Test
  void identifiesRecordOfStreamByShardAndNumber() {
    SourceRecord sent = read("ticks", null, bytes("{}"));
    sent.headers().addString("CamelHeader.CamelAwsKinesisShardId", "shard-1");
    sent.headers().addString("CamelHeader.CamelAwsKinesisSequenceNumber", "7");
    sent.headers().addString("CamelHeader.CamelAwsKinesisPartitionKey", "KBI");

    SourceRecord event = transformed(sent);

    assertThat(header(event, "event-id")).isEqualTo("shard-1-7");
    assertThat(event.key()).isEqualTo(bytes("KBI"));
  }

  @Test
  void passesHeartbeatsAndDropsTombstones() {
    SourceRecord heartbeat =
        transformed(read("__debezium-heartbeat.shop", new Struct(KEY), bytes("{}")));
    assertThat(heartbeat.topic()).isEqualTo("__debezium-heartbeat.shop");
    assertThat(heartbeat.key()).isNull();
    assertThat(transformation.apply(read("in.orders", bytes("o-1"), null))).isNull();
  }

  @Test
  void refusesWrongSettings() {
    assertThatThrownBy(
            () -> transformation.configure(Map.of("source", "shop", "topics", "in.orders")))
        .isInstanceOf(ConfigException.class);
    assertThatThrownBy(() -> transformation.configure(Map.of("source", "shop")))
        .isInstanceOf(ConfigException.class);
  }
}
