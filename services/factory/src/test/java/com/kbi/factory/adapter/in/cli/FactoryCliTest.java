package com.kbi.factory.adapter.in.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FactoryCliTest {

  private static final String PROJECT = "11111111-1111-1111-1111-111111111111";
  private static final String RUN = "22222222-2222-2222-2222-222222222222";

  /** A newline as JSON escapes it: a backslash, then u000a. */
  private static final String NEWLINE = '\\' + "u000a";

  private final ByteArrayOutputStream err = new ByteArrayOutputStream();

  @Test
  void asksForTheRestCallOfEachCommand() {
    assertThat(CliRequest.of(List.of("start", PROJECT, "--input", "3")))
        .isEqualTo(new CliRequest("/v1/projects/" + PROJECT + "/runs", "{\"inputVersion\":3}"));
    String results = "/v1/projects/" + PROJECT + "/runs/" + RUN + "/results";
    assertThat(CliRequest.of(List.of("result", PROJECT, RUN, "closed")))
        .isEqualTo(new CliRequest(results, "{\"result\":\"CLOSED\"}"));
    assertThat(
            CliRequest.of(
                List.of(
                    "result",
                    PROJECT,
                    RUN,
                    "check-failed",
                    "--check",
                    "say \"hi\"\n",
                    "--attempt",
                    "7")))
        .isEqualTo(
            new CliRequest(
                results,
                "{\"result\":\"CHECK_FAILED\",\"check\":\"say \\\"hi\\\""
                    + NEWLINE
                    + "\","
                    + "\"attempt\":\"7\"}"));
  }

  @ParameterizedTest
  @CsvSource({
    "approve",
    "start not-a-uuid --input 1",
    "start 11111111-1111-1111-1111-111111111111 --input 0",
    "start 11111111-1111-1111-1111-111111111111 --input one",
    "result 11111111-1111-1111-1111-111111111111 nothing merged",
    "result 11111111-1111-1111-1111-111111111111 22222222-2222-2222-2222-222222222222 approved",
  })
  void refusesWhatItDoesNotKnow(String words) {
    assertThatThrownBy(() -> CliRequest.of(List.of(words.split(" ", -1))))
        .isInstanceOf(IllegalArgumentException.class);
  }

  /** The token never leaves the machine unencrypted, and both settings are needed. */
  @Test
  void refusesAnAddressThatWouldSendTheTokenInTheClear() {
    List<String> words = List.of("start", PROJECT, "--input", "1");

    assertThat(run(Map.of(), words)).isEqualTo(2);
    assertThat(
            run(
                Map.of("KBI_FACTORY_URL", "http://factory.example", "KBI_FACTORY_TOKEN", "a-token"),
                words))
        .isEqualTo(2);
    assertThat(err.toString(StandardCharsets.UTF_8))
        .contains("KBI_FACTORY_TOKEN is not set")
        .contains("must use https")
        .doesNotContain("a-token");
  }

  private int run(Map<String, String> environment, List<String> words) {
    return new FactoryCli(
            environment,
            new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
            new PrintStream(err, true, StandardCharsets.UTF_8))
        .run(words);
  }
}
