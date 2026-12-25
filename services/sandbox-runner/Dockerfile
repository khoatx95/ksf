# Built from the repository root: docker build -f services/sandbox-runner/Dockerfile .
# (DEC-013 K24 Q1, K34: a distroless base with a Java 21 runtime that jlink builds.)
FROM eclipse-temurin:21-jdk@sha256:a23dfdaf46f0fed2a5332565fe504fc02cfe0149ca68f6a58722ab96020cf68d AS build
WORKDIR /repo
COPY config/maven/ config/maven/
COPY deploy/container/ deploy/container/
COPY services/sandbox-runner/ services/sandbox-runner/
WORKDIR /repo/services/sandbox-runner
# Tests run before delivery (scripts/verify-local.py and CI), not inside the image build.
RUN ./mvnw --batch-mode --no-transfer-progress package -DskipTests \
    && javac -d /probe /repo/deploy/container/HealthProbe.java \
    && jlink \
        --add-modules java.base,java.compiler,java.desktop,java.instrument,java.logging,java.management,java.naming,java.net.http,java.prefs,java.security.jgss,java.security.sasl,java.sql,java.transaction.xa,jdk.crypto.ec,jdk.jfr,jdk.management,jdk.unsupported \
        --strip-debug --no-man-pages --no-header-files --output /jre

FROM gcr.io/distroless/cc-debian13:nonroot@sha256:147226966a55b5d45e282d5c504872f2b0abcc2ef2a3a7eba44f8e175f872bdd
COPY --from=build /jre /opt/java
COPY --from=build /probe /probe
COPY --from=build /repo/services/sandbox-runner/target/sandbox-runner-*.jar /app/application.jar
# The SBOM that delivery attests (scripts/deliver-local.py).
COPY --from=build /repo/services/sandbox-runner/target/classes/META-INF/sbom/application.cdx.json /app/META-INF/sbom/application.cdx.json
USER nonroot
EXPOSE 8080
ENTRYPOINT ["/opt/java/bin/java", "-XX:MaxRAMPercentage=75", "-jar", "/app/application.jar"]
