package com.kbi.etl.application.model.result;

import java.util.Map;
import java.util.stream.Stream;

/**
 * Something that a version of a table was built from (PRD-023 FR-005): a run of an extraction with
 * the version of its source, or a partition of a topic up to an offset.
 *
 * @param position tells its place among the inputs of the version
 * @param value the version of the source, or the offset that was not read yet
 */
public record TableInput(String position, long value) {

  private static final String RUN = "run/";
  private static final String TOPIC = "topic/";

  /** Where a table notes that it has a run; its value is the version of the source. */
  public static String run(String source, Object run) {
    return RUN + source + "/" + run;
  }

  /** Where a table notes how far it has a partition. A topic made anew has another ID. */
  public static String topic(String topicId, int partition) {
    return TOPIC + topicId + "/" + partition;
  }

  /** What the positions of a table say about its inputs. A run that was refused is none. */
  public static Stream<TableInput> of(Map<String, Long> positions) {
    return positions.entrySet().stream()
        .filter(position ->
            (position.getKey().startsWith(RUN) && position.getValue() > 0)
                || position.getKey().startsWith(TOPIC))
        .map(position -> new TableInput(position.getKey(), position.getValue()));
  }

  /** Whether it is a run, and no partition. */
  public boolean isRun() {
    return position.startsWith(RUN);
  }

  /** The source of the run, or the ID of the topic. */
  public String origin() {
    return position.substring(position.indexOf('/') + 1, position.lastIndexOf('/'));
  }

  /** The ID of the run, or the number of the partition. */
  public String part() {
    return position.substring(position.lastIndexOf('/') + 1);
  }
}
