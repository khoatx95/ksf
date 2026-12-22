package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.application.port.out.ContentStore;
import com.kbi.factory.domain.exception.ContentStoreException;
import com.kbi.factory.domain.model.Content;
import java.util.Optional;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/**
 * Object storage over the S3 API: SeaweedFS locally, any compatible service elsewhere (DEC-017).
 */
public final class S3ContentStore implements ContentStore {

  private final S3Client client;
  private final String bucket;

  /** Keeps content in the bucket, which the deployment creates. */
  public S3ContentStore(S3Client client, String bucket) {
    this.client = client;
    this.bucket = bucket;
  }

  @Override
  public void put(String key, Content content) {
    try {
      client.putObject(
          request -> request.bucket(bucket).key(key),
          RequestBody.fromContentProvider(
              content::stream, content.size(), "application/octet-stream"));
    } catch (SdkException e) {
      throw new ContentStoreException(e);
    }
  }

  @Override
  public Optional<Content> get(String key) {
    try {
      // The array is the response's own and is not shared, so it need not be copied.
      return Optional.of(
          Content.wrap(
              client
                  .getObjectAsBytes(request -> request.bucket(bucket).key(key))
                  .asByteArrayUnsafe()));
    } catch (NoSuchKeyException e) {
      return Optional.empty();
    } catch (SdkException e) {
      throw new ContentStoreException(e);
    }
  }

  @Override
  public void delete(String key) {
    try {
      client.deleteObject(request -> request.bucket(bucket).key(key));
    } catch (SdkException e) {
      throw new ContentStoreException(e);
    }
  }
}
