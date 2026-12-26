# Built from the repository root: docker build -f services/etl/connect/Dockerfile .
# Kafka Connect at the version of the broker, with the plugins that pom.xml pins (PRD-020 FR-007). Its
# libraries come from Maven as well, so the same checksums and scans cover them.
FROM eclipse-temurin:21-jdk@sha256:a23dfdaf46f0fed2a5332565fe504fc02cfe0149ca68f6a58722ab96020cf68d AS build
WORKDIR /repo
COPY config/maven/ config/maven/
COPY deploy/container/ deploy/container/
COPY services/etl/mvnw services/etl/mvnw
COPY services/etl/.mvn/wrapper/ services/etl/.mvn/wrapper/
COPY services/etl/connect/ services/etl/connect/
WORKDIR /repo/services/etl/connect
# Tests run before delivery, not inside the image build. The compression libraries would unpack
# themselves to /tmp, where nothing may be run.
RUN ../mvnw --batch-mode --no-transfer-progress package -DskipTests \
    && ../mvnw --batch-mode --no-transfer-progress --file worker/pom.xml package \
    && if [ "$(uname -m)" = aarch64 ]; then snappy=aarch64 zstd=aarch64; else snappy=x86_64 zstd=amd64; fi \
    && mkdir /unpacked /native \
    && (cd /unpacked \
        && jar --extract --file /repo/services/etl/connect/worker/target/libs/snappy-java-*.jar org/xerial/snappy/native/Linux \
        && jar --extract --file /repo/services/etl/connect/worker/target/libs/zstd-jni-*.jar linux \
        && cp "org/xerial/snappy/native/Linux/$snappy/libsnappyjava.so" /native/ \
        && cp "linux/$zstd"/libzstd-jni-*.so /native/libzstd-jni.so) \
    && javac -d /probe /repo/deploy/container/HealthProbe.java \
    && jlink \
        --add-modules java.base,java.compiler,java.desktop,java.instrument,java.logging,java.management,java.naming,java.net.http,java.prefs,java.rmi,java.scripting,java.security.jgss,java.security.sasl,java.sql,java.transaction.xa,java.xml,jdk.crypto.ec,jdk.jfr,jdk.management,jdk.net,jdk.security.auth,jdk.unsupported,jdk.zipfs \
        --strip-debug --no-man-pages --no-header-files --output /jre

FROM gcr.io/distroless/cc-debian13:nonroot@sha256:147226966a55b5d45e282d5c504872f2b0abcc2ef2a3a7eba44f8e175f872bdd
COPY --from=build /jre /opt/java
COPY --from=build /probe /probe
COPY --from=build /native/ /native/
COPY --from=build /repo/services/etl/connect/worker/target/libs/ /app/libs/
COPY --from=build /repo/services/etl/connect/target/plugins/ /plugins/etl/
COPY services/etl/connect/worker.properties services/etl/connect/log4j2.properties /app/config/
# The SBOM that delivery attests (scripts/deliver-local.py).
COPY --from=build /repo/services/etl/connect/target/classes/META-INF/sbom/application.cdx.json /app/META-INF/sbom/application.cdx.json
USER nonroot
EXPOSE 8083
ENTRYPOINT ["/opt/java/bin/java", "-XX:MaxRAMPercentage=60", "-Dlog4j2.configurationFile=/app/config/log4j2.properties", "-Dorg.xerial.snappy.lib.path=/native", "-Dorg.xerial.snappy.lib.name=libsnappyjava.so", "-DZstdNativePath=/native/libzstd-jni.so", "-cp", "/app/libs/*", "org.apache.kafka.connect.cli.ConnectDistributed", "/app/config/worker.properties"]
