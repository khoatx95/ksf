package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.QualityRule;
import com.kbi.etl.domain.model.QualityRule.Kind;
import com.kbi.etl.domain.model.QualityRule.Severity;
import java.time.Instant;
import java.util.Locale;

/**
 * How a dataset did by a rule when it was checked last.
 *
 * @param rule its name; beside the kinds of {@link QualityRule} there are {@link #COMPLETE_RUN} and
 *     {@link #UNIQUE_IN_RUN}, which look at the latest extraction before it is loaded
 * @param measured what was counted, or when the latest record came in seconds since 1970
 * @param limit what the rule allows
 */
public record RuleResult(
    DatasetName dataset,
    String rule,
    Severity severity,
    boolean isMet,
    long measured,
    long limit,
    Instant checkedAt) {

  /** The files of a run are the ones that its manifest names. */
  public static final String COMPLETE_RUN = "complete-run";

  /** No two records of a run have the same key. */
  public static final String UNIQUE_IN_RUN = "unique-in-run";

  /** The name of the rules of the kind. */
  public static String name(Kind kind) {
    return kind.name().toLowerCase(Locale.ROOT);
  }

  /** Whether the rule is met now: data grows old without anybody checking it. */
  public boolean isMetAt(Instant now) {
    return rule.equals(name(Kind.FRESH)) ? now.getEpochSecond() - measured <= limit : isMet;
  }

  /**
   * Whether readers must not get the data of the dataset. A run that was refused is none of it, so
   * what was loaded before is still good.
   */
  public boolean blocksAt(Instant now) {
    return severity == Severity.BLOCKING
        && !rule.equals(COMPLETE_RUN)
        && !rule.equals(UNIQUE_IN_RUN)
        && !isMetAt(now);
  }
}
