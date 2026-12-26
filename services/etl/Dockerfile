# Built from the repository root: docker build -f services/etl/Dockerfile .
# (DEC-013 K24 Q1, K34: a distroless base with a Java 21 runtime that jlink builds.)
# One image; each container turns its own modules on (DEC-032 Q1).
FROM eclipse-temurin:21-jdk@sha256:a23dfdaf46f0fed2a5332565fe504fc02cfe0149ca68f6a58722ab96020cf68d AS build
WORKDIR /repo
COPY config/maven/ config/maven/
COPY deploy/container/ deploy/container/
COPY services/etl/ services/etl/
WORKDIR /repo/services/etl
# Tests run before delivery (scripts/verify-local.py and CI), not inside the image build.
RUN ./mvnw --batch-mode --no-transfer-progress package -DskipTests \
    && mkdir /state /native /unpacked \
    && (cd /unpacked && jar --extract --file /repo/services/etl/target/etl-*.jar BOOT-INF/lib) \
    && (cd /native && jar --extract --file /unpacked/BOOT-INF/lib/rocksdbjni-*.jar \
        librocksdbjni-linux64.so librocksdbjni-linux-aarch64.so) \
    && if [ "$(uname -m)" = aarch64 ]; then duckdb=arm64; else duckdb=amd64; fi \
    && (cd /native && jar --extract --file "$(find ~/.m2 -name 'duckdb_jdbc-*.jar' ! -name '*nolib*')" \
        "libduckdb_java.so_linux_$duckdb" && mv "libduckdb_java.so_linux_$duckdb" libduckdb_java.so) \
    && javac -d /probe /repo/deploy/container/HealthProbe.java \
    && jlink \
        --add-modules java.base,java.compiler,java.desktop,java.instrument,java.logging,java.management,java.naming,java.net.http,java.prefs,java.security.jgss,java.security.sasl,java.sql,java.transaction.xa,jdk.crypto.ec,jdk.jfr,jdk.management,jdk.unsupported \
        --strip-debug --no-man-pages --no-header-files --output /jre

FROM gcr.io/distroless/cc-debian13:nonroot@sha256:147226966a55b5d45e282d5c504872f2b0abcc2ef2a3a7eba44f8e175f872bdd
COPY --from=build /jre /opt/java
COPY --from=build /probe /probe
COPY --from=build /repo/services/etl/target/etl-*.jar /app/application.jar
# The state store of the stream processor and the engine of the transforms (PRD-021). They would unpack
# themselves to /tmp, where nothing may be run.
COPY --from=build /native /native
# The SBOM that delivery attests (scripts/deliver-local.py).
COPY --from=build /repo/services/etl/target/classes/META-INF/sbom/application.cdx.json /app/META-INF/sbom/application.cdx.json
# The volumes of the stream processor (PRD-019) and the transforms get the owner of this directory.
COPY --from=build --chown=nonroot:nonroot /state /state
USER nonroot
EXPOSE 8080
ENTRYPOINT ["/opt/java/bin/java", "-XX:MaxRAMPercentage=75", "-Djava.library.path=/native", "-jar", "/app/application.jar"]
