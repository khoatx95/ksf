package com.kbi.factory.architecture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ComponentRulesTest {
  /**
   * Stand-ins with the real names, so fixtures compile without Spring, Jakarta, Kafka or MapStruct.
   */
  private static final Map<String, String> STAND_INS =
      Map.ofEntries(
          Map.entry("org.springframework.stereotype.Component", annotation("Component")),
          Map.entry(
              "org.springframework.web.bind.annotation.RestController",
              annotation("RestController")),
          Map.entry(
              "org.springframework.context.annotation.Configuration", annotation("Configuration")),
          Map.entry("org.springframework.context.annotation.Bean", annotation("Bean")),
          Map.entry(
              "org.springframework.boot.autoconfigure.SpringBootApplication",
              annotation("SpringBootApplication")),
          Map.entry(
              "org.springframework.kafka.annotation.KafkaListener", annotation("KafkaListener")),
          Map.entry(
              "org.springframework.transaction.annotation.Propagation",
              "public enum Propagation { REQUIRED, REQUIRES_NEW, NESTED, SUPPORTS }"),
          Map.entry(
              "org.springframework.transaction.annotation.Transactional",
              "@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME) public"
                  + " @interface Transactional { Propagation propagation() default"
                  + " Propagation.REQUIRED; }"),
          Map.entry(
              "jakarta.transaction.Transactional",
              "@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME) public"
                  + " @interface Transactional { TxType value() default TxType.REQUIRED; enum"
                  + " TxType { REQUIRED, REQUIRES_NEW, MANDATORY } }"),
          Map.entry("org.springframework.context.annotation.Profile", annotation("Profile")),
          Map.entry("org.springframework.data.domain.Pageable", "public interface Pageable {}"),
          Map.entry("org.springframework.data.domain.Limit", "public interface Limit {}"),
          Map.entry("jakarta.persistence.Entity", annotation("Entity")),
          // MapStruct's annotations have CLASS retention.
          Map.entry(
              "org.mapstruct.Mapper",
              "@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.CLASS)"
                  + " public @interface Mapper {}"),
          Map.entry(
              "org.springframework.kafka.core.KafkaTemplate",
              "public class KafkaTemplate { public void send() {} }"),
          Map.entry("org.springframework.jdbc.core.JdbcTemplate", "public class JdbcTemplate {}"),
          Map.entry(
              "org.springframework.transaction.support.TransactionTemplate",
              "public class TransactionTemplate { public void setPropagationBehavior(int behavior)"
                  + " { } }"),
          Map.entry(
              "org.springframework.context.ApplicationContext",
              "public interface ApplicationContext {}"),
          Map.entry(
              "org.springframework.context.ApplicationContextAware",
              "public interface ApplicationContextAware {}"),
          Map.entry(
              "org.springframework.data.repository.CrudRepository",
              "public interface CrudRepository<T, I> { Iterable<T> findAll(); Iterable<T>"
                  + " findAll(org.springframework.data.domain.Pageable page); }"),
          Map.entry(
              "org.springframework.security.oauth2.jwt.JwtDecoder",
              "public interface JwtDecoder { Object decode(String t); }"),
          Map.entry(
              "com.nimbusds.jwt.SignedJWT",
              "public class SignedJWT { public static SignedJWT parse(String t) { return null; }"
                  + " }"),
          Map.entry(
              "org.springframework.security.crypto.password.PasswordEncoder",
              "public interface PasswordEncoder { String encode(CharSequence raw); }"),
          Map.entry(
              "org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder",
              "public class BCryptPasswordEncoder implements"
                  + " org.springframework.security.crypto.password.PasswordEncoder { public String"
                  + " encode(CharSequence raw) { return \"\"; } }"),
          Map.entry(
              "org.springframework.security.core.context.SecurityContext",
              "public interface SecurityContext { void setAuthentication(Object a); }"),
          Map.entry(
              "org.springframework.security.core.context.SecurityContextHolder",
              "public final class SecurityContextHolder { public static SecurityContext"
                  + " getContext() { return null; } public static void setContext(SecurityContext"
                  + " c) { } public static void clearContext() { } }"));

  @TempDir Path temporary;

  @Test
  void acceptsAServiceThatFollowsPlacementNamingWiringAndTransactions() throws Exception {
    var sources = new HashMap<String, String>();
    sources.put(
        "sample.app.application.port.in.PlaceOrderUseCase",
        "public interface PlaceOrderUseCase { void place(); }");
    sources.put(
        "sample.app.application.port.out.OrderStore",
        "public interface OrderStore { void save(); }");
    sources.put(
        "sample.app.application.service.PlaceOrderService",
        """
        public final class PlaceOrderService implements sample.app.application.port.in.PlaceOrderUseCase {
            private final sample.app.application.port.out.OrderStore store;
            public PlaceOrderService(sample.app.application.port.out.OrderStore store) { this.store = store; }
            public void place() { validate(); store.save(); }
            private void validate() { }
        }
        """);
    sources.put(
        "sample.app.adapter.in.web.OrderController",
        """
        @org.springframework.web.bind.annotation.RestController
        public class OrderController {
            private final sample.app.application.port.in.PlaceOrderUseCase placeOrder;
            public OrderController(sample.app.application.port.in.PlaceOrderUseCase placeOrder) {
                this.placeOrder = placeOrder;
            }
            public OrderResponse create() { placeOrder.place(); return new OrderResponse("ok"); }
            public record OrderResponse(String status) { }
        }
        """);
    sources.put(
        "sample.app.adapter.in.messaging.OrderEventsConsumer",
        """
        public class OrderEventsConsumer {
            @org.springframework.kafka.annotation.KafkaListener void on(String event) { }
        }
        """);
    sources.put(
        "sample.app.adapter.out.persistence.OrderEntity",
        "@jakarta.persistence.Entity public class OrderEntity { private long id; }");
    sources.put(
        "sample.app.adapter.out.persistence.OrderRepository",
        "public interface OrderRepository extends"
            + " org.springframework.data.repository.CrudRepository<OrderEntity, Long> {}");
    sources.put(
        "sample.app.adapter.out.persistence.JpaOrderStore",
        """
        @org.springframework.stereotype.Component
        public class JpaOrderStore implements sample.app.application.port.out.OrderStore {
            private final org.springframework.jdbc.core.JdbcTemplate jdbc;
            public JpaOrderStore(org.springframework.jdbc.core.JdbcTemplate jdbc) { this.jdbc = jdbc; }
            @org.springframework.transaction.annotation.Transactional public void save() { }
        }
        """);
    sources.put(
        "sample.app.adapter.out.messaging.OrderPublisher",
        """
        public class OrderPublisher {
            private final org.springframework.kafka.core.KafkaTemplate kafka;
            public OrderPublisher(org.springframework.kafka.core.KafkaTemplate kafka) { this.kafka = kafka; }
            public void publish() { kafka.send(); }
        }
        """);
    sources.put(
        "sample.app.adapter.out.messaging.OrderMessageMapper",
        "@org.mapstruct.Mapper public interface OrderMessageMapper { }");
    sources.put(
        "sample.app.bootstrap.OrdersApplication",
        "@org.springframework.boot.autoconfigure.SpringBootApplication public class"
            + " OrdersApplication { }");
    sources.put(
        "sample.app.bootstrap.OrderConfig",
        """
        @org.springframework.context.annotation.Configuration
        public class OrderConfig {
            @org.springframework.context.annotation.Bean
            sample.app.application.port.in.PlaceOrderUseCase placeOrder(
                    org.springframework.jdbc.core.JdbcTemplate jdbc,
                    org.springframework.transaction.support.TransactionTemplate transactions,
                    org.springframework.context.ApplicationContext context) {
                return new sample.app.application.service.PlaceOrderService(
                        new sample.app.adapter.out.persistence.JpaOrderStore(jdbc));
            }
        }
        """);
    var result = ComponentRules.evaluate(compile(sources), List.of("sample.app"));
    assertFalse(result.hasViolation(), () -> result.getFailureReport().toString());
  }

  @Test
  void rejectsCatchAllPackages() throws Exception {
    String report =
        violations(
            Map.of(
                "sample.app.common.Strings", "public final class Strings { }",
                "sample.app.application.util.Dates", "public final class Dates { }",
                "sample.app.domain.Utility", "public final class Utility { }"));
    assertEquals(2, count(report, "[" + ComponentRules.NO_CATCH_ALL + "]"), report);
    assertTrue(report.contains("'common'") && report.contains("'util'"), report);
  }

  @Test
  void rejectsComponentsOutsideTheirAdapterGroup() throws Exception {
    String report =
        violations(
            Map.of(
                "sample.app.application.port.in.PlaceOrderUseCase",
                "public interface PlaceOrderUseCase { void place(); }",
                "sample.app.application.port.out.OrderStore",
                "public interface OrderStore { void save(); }",
                "sample.app.adapter.in.messaging.WebhookController",
                "@org.springframework.web.bind.annotation.RestController public class"
                    + " WebhookController { }",
                "sample.app.adapter.out.client.ClientConfig",
                "@org.springframework.context.annotation.Configuration public class ClientConfig {"
                    + " }",
                "sample.app.adapter.in.web.PaymentsConsumer",
                """
                public class PaymentsConsumer { @org.springframework.kafka.annotation.KafkaListener void on(String e) { } }
                """,
                "sample.app.adapter.out.messaging.OutboxEntity",
                "@jakarta.persistence.Entity public class OutboxEntity { private long id; }",
                "sample.app.adapter.in.web.NotificationController",
                """
                public class NotificationController {
                    private final org.springframework.kafka.core.KafkaTemplate kafka;
                    NotificationController(org.springframework.kafka.core.KafkaTemplate kafka) { this.kafka = kafka; }
                }
                """,
                "sample.app.adapter.in.web.PlaceOrderHandler",
                """
                public class PlaceOrderHandler implements sample.app.application.port.in.PlaceOrderUseCase {
                    public void place() { }
                }
                """,
                "sample.app.application.service.InMemoryStore",
                """
                public class InMemoryStore implements sample.app.application.port.out.OrderStore { public void save() { } }
                """));
    assertEquals(7, count(report, "[" + ComponentRules.PLACEMENT + "]"), report);
    for (String expected :
        List.of(
            "Controllers belong in adapter.in.web, not adapter.in.messaging",
            "Spring configuration and bean definitions belong in bootstrap, not adapter.out.client",
            "Message listeners belong in adapter.in.messaging, not adapter.in.web",
            "Persistence belongs in adapter.out.persistence, not adapter.out.messaging",
            "Message producers belong in adapter.out.messaging, not adapter.in.web",
            "Inbound port implementations belong in application.service, not adapter.in.web",
            "Outbound port implementations belong in adapter.out, not application.service")) {
      assertTrue(report.contains(expected), expected + "\n" + report);
    }
  }

  @Test
  void rejectsNamesThatHideTheComponentRole() throws Exception {
    String report =
        violations(
            Map.of(
                "sample.app.adapter.in.web.Orders",
                "@org.springframework.web.bind.annotation.RestController public class Orders { }",
                "sample.app.application.port.in.PlaceOrder",
                "public interface PlaceOrder { }",
                "sample.app.adapter.out.persistence.OrderEntity",
                "@jakarta.persistence.Entity public class OrderEntity { }",
                "sample.app.adapter.out.persistence.Orders",
                "public interface Orders extends"
                    + " org.springframework.data.repository.CrudRepository<OrderEntity, Long> {}",
                "sample.app.adapter.out.persistence.OrderRow",
                "@jakarta.persistence.Entity public class OrderRow { }",
                "sample.app.adapter.in.messaging.OrderEvents",
                """
                public class OrderEvents { @org.springframework.kafka.annotation.KafkaListener void on(String e) { } }
                """,
                "sample.app.bootstrap.Wiring",
                "@org.springframework.context.annotation.Configuration public class Wiring { }",
                "sample.app.bootstrap.OrdersApplication",
                """
                @org.springframework.boot.autoconfigure.SpringBootApplication
                @org.springframework.context.annotation.Configuration
                public class OrdersApplication { }
                """,
                "sample.app.adapter.out.messaging.OrderConverter",
                "@org.mapstruct.Mapper public interface OrderConverter { }"));
    assertEquals(7, count(report, "[" + ComponentRules.NAMING + "]"), report);
    for (String expected :
        List.of(
            "ARCH-NAME-001 controller must end with Controller: sample.app.adapter.in.web.Orders",
            "ARCH-NAME-002 use case must end with UseCase",
            "ARCH-NAME-003 Spring Data repository must end with Repository",
            "ARCH-NAME-004 JPA entity must end with Entity:"
                + " sample.app.adapter.out.persistence.OrderRow",
            "ARCH-NAME-005 message consumer must end with Consumer",
            "ARCH-NAME-007 configuration class must end with Config",
            "ARCH-NAME-008 mapper must end with Mapper")) {
      assertTrue(report.contains(expected), expected + "\n" + report);
    }
    assertFalse(report.contains("OrdersApplication"), report);
  }

  @Test
  void rejectsServiceLocatorsAndConstructionOutsideBootstrap() throws Exception {
    String report =
        violations(
            Map.of(
                "sample.app.application.port.in.PlaceOrderUseCase",
                "public interface PlaceOrderUseCase { void place(); }",
                "sample.app.application.service.PlaceOrderService",
                """
                public class PlaceOrderService implements sample.app.application.port.in.PlaceOrderUseCase {
                    public void place() { }
                }
                """,
                "sample.app.application.service.BatchService",
                "public class BatchService { Object create() { return new PlaceOrderService(); } }",
                "sample.app.adapter.in.web.LookupController",
                """
                public class LookupController {
                    private final org.springframework.context.ApplicationContext context;
                    LookupController(org.springframework.context.ApplicationContext context) { this.context = context; }
                }
                """,
                "sample.app.adapter.out.client.AwareClient",
                "public class AwareClient implements"
                    + " org.springframework.context.ApplicationContextAware { }",
                "sample.app.adapter.in.web.AuditLog",
                "@org.springframework.stereotype.Component public class AuditLog { }",
                "sample.app.adapter.in.web.ReportController",
                """
                public class ReportController {
                    Object audit() { return new AuditLog(); }
                    Object row() { return new Row(); }
                    static final class Row { }
                }
                """));
    assertEquals(4, count(report, "[" + ComponentRules.WIRING + "]"), report);
    assertTrue(
        report.contains("Service locator outside bootstrap")
            && report.contains("ApplicationContextAware"),
        report);
    assertTrue(
        report.contains("BatchService") && report.contains("PlaceOrderService.<init>"), report);
    assertTrue(report.contains("AuditLog.<init>") && !report.contains("Row.<init>"), report);
  }

  @Test
  void rejectsTransactionsOutsideTheirBoundariesAndSelfInvocation() throws Exception {
    String report =
        violations(
            Map.of(
                "sample.app.adapter.in.web.OrderController",
                """
                public class OrderController {
                    @org.springframework.transaction.annotation.Transactional public void create() { }
                }
                """,
                "sample.app.adapter.in.messaging.OrderConsumer",
                "@jakarta.transaction.Transactional public class OrderConsumer { }",
                "sample.app.adapter.out.client.PaymentClient",
                """
                public class PaymentClient {
                    private final org.springframework.transaction.support.TransactionTemplate transactions;
                    PaymentClient(org.springframework.transaction.support.TransactionTemplate t) { this.transactions = t; }
                }
                """,
                "sample.app.adapter.out.persistence.OrderStore",
                """
                public class OrderStore {
                    @org.springframework.transaction.annotation.Transactional public void save() { }
                    public void saveAll() { save(); }
                }
                """));
    assertEquals(4, count(report, "[" + ComponentRules.TRANSACTIONS + "]"), report);
    assertTrue(
        report.contains("not adapter.in.web")
            && report.contains("not adapter.in.messaging")
            && report.contains("not adapter.out.client"),
        report);
    assertTrue(
        report.contains("Self-invocation bypasses the transactional proxy")
            && report.contains("OrderStore.save()"),
        report);
  }

  @Test
  void acceptsSecurityLibrariesInTheirApprovedPlaces() throws Exception {
    var result =
        ComponentRules.evaluate(
            compile(
                Map.of(
                    "sample.app.bootstrap.SecurityConfig",
                        """
                        public class SecurityConfig {
                            org.springframework.security.crypto.password.PasswordEncoder encoder() {
                                return new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();
                            }
                            String issuer() { return System.getenv("ISSUER"); }
                            void reset() { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
                        }
                        """,
                    "sample.app.adapter.in.web.TokenFilter",
                        """
                        public class TokenFilter {
                            private org.springframework.security.oauth2.jwt.JwtDecoder decoder;
                            Object parse(String token) { return com.nimbusds.jwt.SignedJWT.parse(token); }
                            void clear() { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
                        }
                        """,
                    "sample.app.adapter.out.crypto.AesCipher",
                        """
                        public class AesCipher {
                            Object cipher() throws Exception { return javax.crypto.Cipher.getInstance("AES/GCM/NoPadding"); }
                        }
                        """,
                    "sample.app.adapter.out.security.PasswordHasher",
                        """
                        public class PasswordHasher {
                            private final org.springframework.security.crypto.password.PasswordEncoder encoder;
                            PasswordHasher(org.springframework.security.crypto.password.PasswordEncoder encoder) {
                                this.encoder = encoder;
                            }
                            String hash(String raw) { return encoder.encode(raw); }
                        }
                        """)),
            List.of("sample.app"));
    assertFalse(result.hasViolation(), () -> result.getFailureReport().toString());
  }

  @Test
  void rejectsSecurityLibrariesOutsideTheirApprovedPlaces() throws Exception {
    String report =
        violations(
            Map.of(
                "sample.app.adapter.out.persistence.TokenStore",
                    """
                    public class TokenStore {
                        private org.springframework.security.oauth2.jwt.JwtDecoder decoder;
                        Object parse(String token) { return com.nimbusds.jwt.SignedJWT.parse(token); }
                    }
                    """,
                "sample.app.adapter.out.client.IdTokenClient",
                    """
                    public class IdTokenClient {
                        private org.springframework.security.oauth2.jwt.JwtDecoder decoder;
                    }
                    """,
                "sample.app.application.service.Hashing",
                    """
                    public class Hashing {
                        Object cipher() throws Exception { return javax.crypto.Cipher.getInstance("AES/GCM/NoPadding"); }
                        String home() { return System.getProperty("user.home"); }
                    }
                    """,
                "sample.app.adapter.in.web.Encoders",
                    """
                    public class Encoders {
                        Object encoder() { return new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(); }
                    }
                    """,
                "sample.app.adapter.out.persistence.Impersonation",
                    """
                    public class Impersonation {
                        void run() {
                            org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(null);
                            org.springframework.security.core.context.SecurityContextHolder.clearContext();
                            String key = System.getenv("KEY");
                        }
                    }
                    """));
    assertTrue(
        report.contains(
            "JWT processing belongs in bootstrap or adapter.in.web, not adapter.out.persistence"),
        report);
    assertTrue(
        report.contains("JWT processing belongs in bootstrap or adapter.in.web, not adapter.out.client"),
        report);
    assertTrue(report.contains("SignedJWT") && report.contains("JwtDecoder"), report);
    assertTrue(
        report.contains("Cryptography belongs in adapter.out, not application.service"), report);
    assertTrue(
        report.contains("Password encoder implementations belong in bootstrap, not adapter.in.web"),
        report);
    assertEquals(
        2,
        count(
            report,
            "Security context changes belong in bootstrap or adapter.in, not "
                + "adapter.out.persistence"),
        report);
    assertEquals(2, count(report, "Environment access belongs in bootstrap"), report);
  }

  @Test
  void acceptsTheDefaultPropagation() throws Exception {
    var result =
        ComponentRules.evaluate(
            compile(
                Map.of(
                    "sample.app.adapter.out.persistence.OrderRepository",
                        """
                        public interface OrderRepository extends org.springframework.data.repository.CrudRepository<String, Long> {
                            java.util.List<String> findByStatus(String status, org.springframework.data.domain.Pageable page);
                            java.util.List<String> findTop10ByStatus(String status);
                            java.util.stream.Stream<String> findByCustomer(String c, org.springframework.data.domain.Limit l);
                            java.util.Optional<String> findByCode(String code);
                        }
                        """,
                    "sample.app.adapter.out.persistence.OrderStore",
                        """
                        public class OrderStore {
                            private final OrderRepository orders;
                            OrderStore(OrderRepository orders) { this.orders = orders; }
                            @org.springframework.transaction.annotation.Transactional public void save() { }
                            @org.springframework.transaction.annotation.Transactional(
                                    propagation = org.springframework.transaction.annotation.Propagation.REQUIRED)
                            public void update() { }
                            @jakarta.transaction.Transactional public void remove() { }
                            Iterable<String> page(org.springframework.data.domain.Pageable p) { return orders.findAll(p); }
                        }
                        """)),
            List.of("sample.app"));
    assertFalse(result.hasViolation(), () -> result.getFailureReport().toString());
  }

  @Test
  void rejectsOtherPropagation() throws Exception {
    String report =
        violations(
            Map.of(
                "sample.app.adapter.out.persistence.OrderRepository",
                    """
                    public interface OrderRepository extends org.springframework.data.repository.CrudRepository<String, Long> {
                        java.util.List<String> findByStatus(String status);
                        java.util.stream.Stream<String> streamByCustomer(String customer);
                    }
                    """,
                "sample.app.adapter.out.persistence.OrderStore",
                    """
                    public class OrderStore {
                        private final OrderRepository orders;
                        OrderStore(OrderRepository orders) { this.orders = orders; }
                        @org.springframework.transaction.annotation.Transactional(
                                propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
                        public void audit() { }
                        @jakarta.transaction.Transactional(jakarta.transaction.Transactional.TxType.MANDATORY)
                        public void remove() { }
                        void configure(org.springframework.transaction.support.TransactionTemplate template) {
                            template.setPropagationBehavior(3);
                        }
                        Iterable<String> all() { return orders.findAll(); }
                    }
                    """,
                "sample.app.bootstrap.LocalConfig",
                    """
                    @org.springframework.context.annotation.Profile
                    public class LocalConfig {
                        @org.springframework.context.annotation.Profile Object local() { return null; }
                    }
                    """));
    assertEquals(3, count(report, "[" + ComponentRules.TRANSACTIONS + "]"), report);
    assertTrue(
        report.contains("declares REQUIRES_NEW")
            && report.contains("declares MANDATORY")
            && report.contains("setPropagationBehavior"),
        report);
  }

  @Test
  void ignoresClassesOutsideTheConfiguredServices() throws Exception {
    var result =
        ComponentRules.evaluate(
            compile(
                Map.of(
                    "sample.generated.Legacy",
                    "@org.springframework.web.bind.annotation.RestController public class Legacy {"
                        + " }")),
            List.of("sample.app"));
    assertFalse(result.hasViolation(), () -> result.getFailureReport().toString());
  }

  private String violations(Map<String, String> sources) throws Exception {
    var result = ComponentRules.evaluate(compile(sources), List.of("sample.app"));
    assertTrue(result.hasViolation(), "Expected violations");
    return result.getFailureReport().toString();
  }

  private JavaClasses compile(Map<String, String> sources) throws Exception {
    var all = new HashMap<>(STAND_INS);
    all.putAll(sources);
    Path output = Files.createDirectories(temporary.resolve("classes"));
    var arguments = new ArrayList<>(List.of("--release", "21", "-d", output.toString()));
    for (var source : all.entrySet()) {
      Path file = temporary.resolve("src/" + source.getKey().replace('.', '/') + ".java");
      Files.createDirectories(file.getParent());
      String packageName = source.getKey().substring(0, source.getKey().lastIndexOf('.'));
      Files.writeString(file, "package " + packageName + ";\n" + source.getValue());
      arguments.add(file.toString());
    }
    assertEquals(
        0,
        ToolProvider.getSystemJavaCompiler()
            .run(null, null, null, arguments.toArray(String[]::new)),
        "Component fixtures must compile");
    return new ClassFileImporter().importPaths(output);
  }

  private static String annotation(String name) {
    return "@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME) public"
               + " @interface "
        + name
        + " {}";
  }

  private static int count(String text, String part) {
    int count = 0;
    for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + part.length())) {
      count++;
    }
    return count;
  }
}
