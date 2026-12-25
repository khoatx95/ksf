package com.kbi.factory.adapter.in.cli;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** The REST call that a command line asks for: a path and the JSON to post there. */
record CliRequest(String path, String body) {

  private static final String CHECK_FAILED = "check-failed";

  /** The words of the command line as a call; anything else is refused with the reason. */
  static CliRequest of(List<String> words) {
    if (words.size() == 4 && "start".equals(words.get(0)) && "--input".equals(words.get(2))) {
      return start(words.get(1), words.get(3));
    }
    if (words.size() >= 4 && "result".equals(words.get(0))) {
      return result(words.get(1), words.get(2), words.subList(3, words.size()));
    }
    throw new IllegalArgumentException("unknown command");
  }

  private static CliRequest start(String project, String input) {
    int version = Integer.parseInt(input);
    if (version < 1) {
      throw new IllegalArgumentException("the input version starts at 1");
    }
    return new CliRequest(runs(project), "{\"inputVersion\":" + version + "}");
  }

  private static CliRequest result(String project, String run, List<String> rest) {
    String path = runs(project) + "/" + UUID.fromString(run) + "/results";
    String result = rest.get(0);
    if (rest.size() == 1 && ("merged".equals(result) || "closed".equals(result))) {
      return new CliRequest(path, "{\"result\":" + quoted(result.toUpperCase(Locale.ROOT)) + "}");
    }
    if (rest.size() == 5
        && CHECK_FAILED.equals(result)
        && "--check".equals(rest.get(1))
        && "--attempt".equals(rest.get(3))) {
      return new CliRequest(
          path,
          "{\"result\":\"CHECK_FAILED\",\"check\":"
              + quoted(rest.get(2))
              + ",\"attempt\":"
              + quoted(rest.get(4))
              + "}");
    }
    throw new IllegalArgumentException("unknown result");
  }

  private static String runs(String project) {
    return "/v1/projects/" + UUID.fromString(project) + "/runs";
  }

  /** The text as a JSON string. */
  private static String quoted(String text) {
    StringBuilder json = new StringBuilder("\"");
    text.chars()
        .forEach(character -> {
          if (character == '"' || character == '\\') {
            json.append('\\').append((char) character);
          } else if (character < ' ') {
            json.append(String.format(Locale.ROOT, "\\u%04x", character));
          } else {
            json.append((char) character);
          }
        });
    return json.append('"').toString();
  }
}
