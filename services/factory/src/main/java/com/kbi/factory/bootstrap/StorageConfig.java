package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.out.crypto.Sha256ContentDigester;
import com.kbi.factory.adapter.out.persistence.adapter.S3ContentStore;
import com.kbi.factory.bootstrap.properties.StorageProperties;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/** The object storage client and the store of the artifacts (DEC-017). */
@Configuration(proxyBeanMethods = false)
class StorageConfig {

  // A slow or dead store cannot hang a request (STD-REL-01); an attempt covers 64 MiB.
  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
  private static final Duration SOCKET_TIMEOUT = Duration.ofSeconds(10);
  private static final Duration ATTEMPT_TIMEOUT = Duration.ofSeconds(30);
  private static final Duration CALL_TIMEOUT = Duration.ofSeconds(60);

  @Bean
  S3Client s3Client(StorageProperties properties) {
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
  S3ContentStore contentStore(S3Client client, StorageProperties properties) {
    return new S3ContentStore(client, properties.bucket());
  }

  @Bean
  Sha256ContentDigester contentDigester() {
    return new Sha256ContentDigester();
  }
}
