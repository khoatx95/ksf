# Built from the repository root: docker build -f services/etl/spark/Dockerfile .
# Spark in one process behind POST /jobs (PRD-021 FR-006), with the libraries that pom.xml pins.
FROM eclipse-temurin:21-jdk@sha256:a23dfdaf46f0fed2a5332565fe504fc02cfe0149ca68f6a58722ab96020cf68d AS build
WORKDIR /repo
COPY config/maven/ config/maven/
COPY deploy/container/ deploy/container/
COPY services/etl/mvnw services/etl/mvnw
COPY services/etl/.mvn/wrapper/ services/etl/.mvn/wrapper/
COPY services/etl/spark/ services/etl/spark/
WORKDIR /repo/services/etl/spark
# Tests run before delivery, not inside the image build. The compression libraries would unpack
# themselves to /tmp, where nothing may be run.
RUN ../mvnw --batch-mode --no-transfer-progress package -DskipTests \
    && if [ "$(uname -m)" = aarch64 ]; then snappy=aarch64 zstd=aarch64; else snappy=x86_64 zstd=amd64; fi \
    && mkdir /unpacked /native /work \
    && (cd /unpacked \
        && jar --extract --file /repo/services/etl/spark/target/libs/snappy-java-*.jar org/xerial/snappy/native/Linux \
        && jar --extract --file /repo/services/etl/spark/target/libs/zstd-jni-*.jar linux \
        && cp "org/xerial/snappy/native/Linux/$snappy/libsnappyjava.so" /native/ \
        && cp "linux/$zstd"/libzstd-jni-*.so /native/libzstd-jni.so) \
    && javac -d /probe /repo/deploy/container/HealthProbe.java \
    && jlink \
        --add-modules java.base,java.compiler,java.desktop,java.instrument,java.logging,java.management,java.naming,java.net.http,java.rmi,java.scripting,java.security.jgss,java.security.sasl,java.sql,java.xml,jdk.crypto.ec,jdk.httpserver,jdk.jfr,jdk.management,jdk.net,jdk.security.auth,jdk.unsupported,jdk.zipfs \
        --strip-debug --no-man-pages --no-header-files --output /jre

FROM gcr.io/distroless/cc-debian13:nonroot@sha256:147226966a55b5d45e282d5c504872f2b0abcc2ef2a3a7eba44f8e175f872bdd
COPY --from=build /jre /opt/java
COPY --from=build /probe /probe
COPY --from=build /native/ /native/
COPY --from=build /repo/services/etl/spark/target/libs/ /app/libs/
# The SBOM that delivery attests (scripts/deliver-local.py).
COPY --from=build /repo/services/etl/spark/target/classes/META-INF/sbom/application.cdx.json /app/META-INF/sbom/application.cdx.json
# The volume for results that do not fit into memory gets the owner of this directory.
COPY --from=build --chown=nonroot:nonroot /work /work
USER nonroot
EXPOSE 8080
ENTRYPOINT ["/opt/java/bin/java", "-XX:MaxRAMPercentage=60", "-Dorg.xerial.snappy.lib.path=/native", "-Dorg.xerial.snappy.lib.name=libsnappyjava.so", "-DZstdNativePath=/native/libzstd-jni.so", "-jar", "/app/libs/etl-spark-0.1.0.jar"]
