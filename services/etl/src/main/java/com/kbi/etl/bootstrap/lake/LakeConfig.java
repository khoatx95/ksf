package com.kbi.etl.bootstrap.lake;

import com.kbi.etl.adapter.out.persistence.S3LakeStore;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.AnyNestedCondition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/** The object storage of the lake, for the containers whose modules use it. */
@Configuration(proxyBeanMethods = false)
@Conditional(LakeConfig.IsUsed.class)
@EnableConfigurationProperties(LakeProperties.class)
class LakeConfig {

  /** One of the modules that use it is on. */
  static class IsUsed extends AnyNestedCondition {

    IsUsed() {
      super(ConfigurationPhase.PARSE_CONFIGURATION);
    }

    @ConditionalOnBooleanProperty("etl.features.batch-extraction")
    static class Extraction {}

    @ConditionalOnBooleanProperty("etl.features.lakehouse")
    static class Lakehouse {}
  }

  // A slow or dead store cannot hang a worker (STD-REL-01); an attempt covers a part of 128 MB.
  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
  private static final Duration SOCKET_TIMEOUT = Duration.ofSeconds(30);
  private static final Duration ATTEMPT_TIMEOUT = Duration.ofSeconds(60);
  private static final Duration CALL_TIMEOUT = Duration.ofSeconds(150);

  @Bean
  S3Client lakeClient(LakeProperties properties) {
    return S3Client.builder()
        .endpointOverride(properties.endpoint())
        .region(Region.of(properties.region()))
        .credentialsProvider(
            StaticCredentialsProvider.create(
                AwsBasicCredentials.create(properties.accessKey(), properties.secretKey())))
        // Buckets in the path: compatible stores have no DNS name for each bucket.
        .forcePathStyle(true)
        .httpClientBuilder(
            UrlConnectionHttpClient.builder()
                .connectionTimeout(CONNECT_TIMEOUT)
                .socketTimeout(SOCKET_TIMEOUT))
        .overrideConfiguration(override ->
            override.apiCallAttemptTimeout(ATTEMPT_TIMEOUT).apiCallTimeout(CALL_TIMEOUT))
        .build();
  }

  @Bean
  S3LakeStore lakeStore(S3Client client, LakeProperties properties) {
    return new S3LakeStore(client, properties.bucket());
  }
}
