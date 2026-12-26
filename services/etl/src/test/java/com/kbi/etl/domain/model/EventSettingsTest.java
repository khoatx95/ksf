package com.kbi.etl.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.etl.domain.exception.InvalidSourceException;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class EventSettingsTest {

  private static SourceDefinition source(
      SourceType type, @Nullable String key, Map<String, String> options) {
    return new SourceDefinition(
        type,
        type == SourceType.MQTT ? URI.create("mqtts://broker.example.com") : null,
        new DatasetName("orders"),
        null,
        "owner",
        key,
        Classification.INTERNAL,
        new SecretReference("etl/sources/a"),
        options,
        true);
  }

  @Test
  void hasTheDefaultsOfThePrd() {
    EventSettings settings = EventSettings.of(source(SourceType.WEBHOOK, null, Map.of()));

    assertThat(settings).isEqualTo(new EventSettings(600, null, "/id", null));
  }

  @Test
  void readsNamesAndPointers() {
    assertThat(EventSettings.of(source(SourceType.WEBHOOK, "orderId", Map.of())).orderingKey())
        .isEqualTo("/orderId");
    assertThat(EventSettings.of(source(SourceType.WEBHOOK, "a/b~c", Map.of())).orderingKey())
        .isEqualTo("/a~1b~0c");
    EventSettings settings =
        EventSettings.of(
            source(
                SourceType.MQTT,
                "/device/id",
                Map.of("mqtt.topic", "plant/+", "id.field", "/meta/id", "rate.per-minute", "5")));
    assertThat(settings).isEqualTo(new EventSettings(5, "/device/id", "/meta/id", "plant/+"));
  }

  @Test
  void refusesWhatTheIngestionCouldNotUse() {
    for (SourceDefinition broken :
        List.of(
            source(SourceType.MQTT, null, Map.of()),
            source(SourceType.MQTT, null, Map.of("mqtt.topic", " ")),
            source(SourceType.WEBHOOK, null, Map.of("mqtt.topic", "a")),
            source(SourceType.CLICKSTREAM, null, Map.of("rate.per-minute", "0")),
            source(SourceType.CLICKSTREAM, null, Map.of("id.field", "id")))) {
      assertThatThrownBy(() -> EventSettings.of(broken))
          .as(broken.toString())
          .isInstanceOf(InvalidSourceException.class);
    }
  }
}
