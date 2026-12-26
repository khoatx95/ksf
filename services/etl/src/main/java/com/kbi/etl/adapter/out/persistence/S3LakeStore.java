package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.result.LakeObject;
import com.kbi.etl.application.model.result.StoredObject;
import com.kbi.etl.application.port.out.LakeStore;
import com.kbi.etl.domain.exception.StepFailedException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;

/** The lake over the S3 API: SeaweedFS locally, any compatible service elsewhere. */
public final class S3LakeStore implements LakeStore {

  private static final int CONFLICT = 409;
  private static final int PRECONDITION_FAILED = 412;

  private final S3Client client;
  private final String bucket;

  /** Keeps objects in the bucket, which the deployment creates. */
  public S3LakeStore(S3Client client, String bucket) {
    this.client = client;
    this.bucket = bucket;
  }

  @Override
  public LakeObject put(String key, byte[] content) {
    try {
      client.putObject(request -> request.bucket(bucket).key(key), RequestBody.fromBytes(content));
      return describe(key, content);
    } catch (SdkException e) {
      throw unavailable(e);
    }
  }

  @Override
  public boolean putNew(String key, byte[] content) {
    try {
      client.putObject(
          request -> request.bucket(bucket).key(key).ifNoneMatch("*"),
          RequestBody.fromBytes(content));
      return true;
    } catch (S3Exception e) {
      if (e.statusCode() == PRECONDITION_FAILED || e.statusCode() == CONFLICT) {
        return false;
      }
      throw unavailable(e);
    } catch (SdkException e) {
      throw unavailable(e);
    }
  }

  @Override
  public LakeObject describe(String key, byte[] content) {
    return new LakeObject(key, content.length, sha256(content));
  }

  @Override
  public Optional<byte[]> read(String key) {
    try {
      return Optional.of(
          client.getObjectAsBytes(request -> request.bucket(bucket).key(key)).asByteArrayUnsafe());
    } catch (NoSuchKeyException e) {
      return Optional.empty();
    } catch (SdkException e) {
      throw unavailable(e);
    }
  }

  @Override
  public List<String> list(String prefix) {
    return objects(prefix).stream().map(StoredObject::key).toList();
  }

  @Override
  public List<StoredObject> objects(String prefix) {
    try {
      return client
          .listObjectsV2Paginator(request -> request.bucket(bucket).prefix(prefix))
          .contents()
          .stream()
          .map(object -> new StoredObject(object.key(), object.size(), object.lastModified()))
          .toList();
    } catch (SdkException e) {
      throw unavailable(e);
    }
  }

  @Override
  public void delete(String key) {
    try {
      client.deleteObject(request -> request.bucket(bucket).key(key));
    } catch (SdkException e) {
      throw unavailable(e);
    }
  }

  private static StepFailedException unavailable(SdkException cause) {
    return new StepFailedException("The lake does not take or give data", cause);
  }

  private static String sha256(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
