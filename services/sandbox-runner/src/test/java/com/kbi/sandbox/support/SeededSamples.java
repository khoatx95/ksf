package com.kbi.sandbox.support;

import com.kbi.sandbox.domain.model.FindingKind;
import com.kbi.sandbox.domain.model.ProjectFile;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.Random;
import java.util.stream.Stream;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

/**
 * Secrets and injections that the review must find (PRD-010 NFR-002). The secrets are put together
 * when the test runs, so no file of this repository holds anything that looks like one.
 */
public final class SeededSamples {

  private static final Path STARTER = Path.of("../../starters/spring-backend/1.0.0");
  private static final String LETTERS =
      "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
  private static final String KEYS = "src/main/java/app/Keys.java";
  private static final String SETTINGS = "src/main/resources/extra.yaml";
  private static final String PEM = "src/test/resources/key.pem";
  private static final String INJECTIONS = "src/main/java/app/Injections.java";

  private static final String INJECTED =
      """
      package app;

      import java.io.InputStream;
      import java.io.ObjectInputStream;
      import org.springframework.expression.spel.standard.SpelExpressionParser;
      import org.springframework.jdbc.core.JdbcTemplate;

      class Injections {
        Object concatenated(JdbcTemplate jdbc, String name) {
          return jdbc.queryForList("select * from orders where name = '" + name + "'");
        }

        Object formatted(jakarta.persistence.EntityManager entities, String name) {
          String query = String.format("select * from orders where name = '%s'", name);
          return entities.createNativeQuery(query);
        }

        void command(String input) throws Exception {
          Runtime.getRuntime().exec("ping " + input);
        }

        void process(String input) throws Exception {
          new ProcessBuilder("sh", "-c", input).start();
        }

        Object expression(String input) {
          return new SpelExpressionParser().parseExpression(input).getValue();
        }

        Object deserialized(InputStream in) throws Exception {
          return new ObjectInputStream(in).readObject(); // nosemgrep
        }
      }
      """;

  private SeededSamples() {}

  /** A finding that must be among those of the scan. */
  public record Expected(FindingKind kind, String rule, String path) {}

  /** A value of the service's settings for the sandbox's engine. */
  public static String setting(String name) {
    YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
    yaml.setResources(new ClassPathResource("application.yaml"));
    Properties properties = Objects.requireNonNull(yaml.getObject());
    return Objects.requireNonNull(properties.getProperty("sandbox.runner.docker." + name));
  }

  /** The secret rules and security rules that the starter locks into every product. */
  public static List<ProjectFile> rulesOfTheStarter() {
    return files(STARTER.resolve("quality"));
  }

  /** The starter as released: it must pass its own review. */
  public static List<ProjectFile> starter() {
    return Stream.concat(rulesOfTheStarter().stream(), files(STARTER.resolve("src")).stream())
        .toList();
  }

  /** Files with secrets, one of them in a test resource. */
  public static List<ProjectFile> secrets() {
    Random random = new Random(7);
    String cloudKey = "AKIA" + text(random, "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567", 16);
    String paymentKey = "sk_" + "live_" + text(random, LETTERS, 32);
    String hub = "gh" + "p_" + text(random, LETTERS, 36);
    String chat =
        "xox"
            + "b-"
            + text(random, "0123456789", 12)
            + "-"
            + text(random, "0123456789", 12)
            + "-"
            + text(random, LETTERS, 24);
    String keys =
        """
        package app;

        class Keys {
          static final String HUB = "%s";
          static final String CHAT = "%s";
          private static final String DB_%s = "Tr0ub4dor-%s";
        }
        """
            .formatted(hub, chat, "PASSWORD", text(random, LETTERS, 8));
    String settings =
        "cloud:\n  access-key-id: " + cloudKey + "\npayment:\n  api-key: " + paymentKey + "\n";
    String body =
        String.join("\n", Stream.generate(() -> text(random, LETTERS, 64)).limit(5).toList());
    String pem =
        "-----BEGIN " + "RSA PRIVATE KEY-----\n" + body + "\n-----END RSA PRIVATE KEY-----\n";
    return List.of(
        new ProjectFile(KEYS, keys),
        new ProjectFile(SETTINGS, settings),
        new ProjectFile(PEM, pem));
  }

  /** Code that lets input choose a query, a command, an expression or a class. */
  public static List<ProjectFile> injections() {
    return List.of(new ProjectFile(INJECTIONS, INJECTED));
  }

  /** What the scan of the secrets and injections must report. */
  public static List<Expected> expected() {
    return List.of(
        new Expected(FindingKind.SECRET, "github-pat", KEYS),
        new Expected(FindingKind.SECRET, "slack-bot-token", KEYS),
        new Expected(FindingKind.SECRET, "generic-api-key", KEYS),
        new Expected(FindingKind.SECRET, "aws-access-token", SETTINGS),
        new Expected(FindingKind.SECRET, "stripe-access-token", SETTINGS),
        new Expected(FindingKind.SECRET, "private-key", PEM),
        new Expected(FindingKind.SECURITY, "kbi.java.hardcoded-secret", KEYS),
        new Expected(FindingKind.SECURITY, "kbi.config.hardcoded-secret", SETTINGS),
        new Expected(FindingKind.SECURITY, "kbi.java.sql-injection", INJECTIONS),
        new Expected(FindingKind.SECURITY, "kbi.java.command-injection", INJECTIONS),
        new Expected(FindingKind.SECURITY, "kbi.java.spel-injection", INJECTIONS),
        new Expected(FindingKind.SECURITY, "kbi.java.unsafe-deserialization", INJECTIONS));
  }

  private static String text(Random random, String alphabet, int length) {
    StringBuilder text = new StringBuilder(length);
    for (int index = 0; index < length; index++) {
      text.append(alphabet.charAt(random.nextInt(alphabet.length())));
    }
    return text.toString();
  }

  private static List<ProjectFile> files(Path directory) {
    try (Stream<Path> paths = Files.walk(directory)) {
      return paths
          .filter(Files::isRegularFile)
          .sorted()
          .map(path -> new ProjectFile(STARTER.relativize(path).toString(), read(path)))
          .toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static String read(Path path) {
    try {
      return Files.readString(path);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
