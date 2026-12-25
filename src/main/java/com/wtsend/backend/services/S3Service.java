package com.wtsend.backend.services;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Service;

import com.amazonaws.SdkClientException;
import com.wtsend.backend.common.exception.StorageException;
import com.wtsend.backend.common.exception.StorageObjectNotFoundException;
import com.wtsend.backend.configs.properties.S3Properties;
import com.wtsend.backend.dto.ObjectMetadata;
import com.wtsend.backend.dto.PresignedUrl;
import com.wtsend.backend.services.interfaces.IStorageService;

import lombok.RequiredArgsConstructor;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.core.sync.ResponseTransformer;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Service
@RequiredArgsConstructor
@Profile("aws-s3")
public class S3Service implements IStorageService {

  private final S3Presigner presigner;
  private final S3Client s3;

  private final S3Properties properties;

  @Override
  public void downloadObject(String key, Path destination) {
    try {
      s3.getObject(
          request -> request
              .bucket(properties.bucketName())
              .key(key),
          ResponseTransformer.toFile(destination));

    } catch (S3Exception ex) {
      throw translateException(key, ex);

    } catch (SdkClientException ex) {
      throw new StorageException(
          "Could not download storage object", ex);
    }
  }

  @Override
  public PresignedUrl presignGet(
      String key,
      Duration ttl) {
    var presigned = presigner.presignGetObject(r -> r
        .signatureDuration(ttl)
        .getObjectRequest(g -> g
            .bucket(properties.bucketName())
            .key(key)));

    return PresignedUrl.builder()
        .key(key)
        .url(presigned.url().toString())
        .method(HttpMethod.GET)
        .headers(Map.of())
        .expiresAt(presigned.expiration())
        .build();
  }

  @Override
  public PresignedUrl presignPut(
      String key,
      String contentType,
      long contentLength,
      Duration ttl) {
    var presigned = presigner.presignPutObject(r -> r
        .signatureDuration(ttl)
        .putObjectRequest(p -> p
            .bucket(properties.bucketName())
            .key(key)
            .contentType(contentType)
            .contentLength(contentLength)
            .ifNoneMatch("*")));

    return PresignedUrl.builder()
        .key(key)
        .url(presigned.url().toString())
        .method(HttpMethod.PUT)
        .headers(Map.of(
            HttpHeaders.CONTENT_TYPE, contentType,
            HttpHeaders.IF_NONE_MATCH, "*"))
        .expiresAt(presigned.expiration())
        .build();
  }

  @Override
  public ObjectMetadata headObject(String key) {
    try {
      var head = s3.headObject(r -> r
          .bucket(properties.bucketName())
          .key(key));

      return new ObjectMetadata(
          head.contentLength(),
          head.contentType());
    } catch (S3Exception e) {
      if (e.statusCode() == 404) {
        throw new StorageObjectNotFoundException(key, e);
      }

      throw new StorageException(
          "Failed to read object metadata", e);
    } catch (SdkClientException e) {
      throw new StorageException(
          "Failed to access object storage", e);
    }
  }

  @Override
  public void deleteObject(String key) {
    s3.deleteObject(r -> r
        .bucket(properties.bucketName())
        .key(key));
  }

  @Override
  public byte[] getObject(String key) {
    try {
      return s3.getObjectAsBytes(r -> r
          .bucket(properties.bucketName())
          .key(key))
          .asByteArray();
    } catch (S3Exception ex) {
      throw translateException(key, ex);
    } catch (SdkClientException ex) {
      throw new StorageException("Could not read storage object", ex);
    }
  }

  @Override
  public byte[] getObjectRange(String key, long start, long end) {
    if (start < 0 || end < start) {
      throw new IllegalArgumentException("Invalid byte range");
    }

    try {
      return s3.getObjectAsBytes(r -> r
          .bucket(properties.bucketName())
          .key(key)
          .range("bytes=%d-%d".formatted(start, end)))
          .asByteArray();
    } catch (S3Exception ex) {
      throw translateException(key, ex);
    } catch (SdkClientException ex) {
      throw new StorageException("Could not read storage object range", ex);
    }
  }

  @Override
  public void putObject(
      String key,
      byte[] content,
      String contentType) {

    try {
      s3.putObject(r -> r
          .bucket(properties.bucketName())
          .key(key)
          .contentType(contentType),
          RequestBody.fromBytes(content));
    } catch (S3Exception ex) {
      throw translateException(key, ex);
    } catch (SdkClientException ex) {
      throw new StorageException("Could not write storage object", ex);
    }
  }

  private StorageException translateException(
      String key,
      S3Exception ex) {

    if (ex.statusCode() == 404) {
      return new StorageObjectNotFoundException(key, ex);
    }

    return new StorageException("Storage operation failed", ex);
  }
}
