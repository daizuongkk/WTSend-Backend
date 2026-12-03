package com.wtsend.backend.services;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Service;

import com.wtsend.backend.dto.response.PresignedUrlResponse;
import com.wtsend.backend.services.interfaces.IStorageService;

import lombok.RequiredArgsConstructor;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Service
@RequiredArgsConstructor
public class S3Service implements IStorageService {
  private final S3Presigner presigner;

  @Value("${aws.s3.bucket-name}")
  private String bucket;

  @Override
  public PresignedUrlResponse presignGet(String key, Duration ttl) {

    return PresignedUrlResponse.builder()

        .key(key)
        .url(presigner.presignGetObject(r -> r
            .signatureDuration(ttl)
            .getObjectRequest(g -> g
                .bucket(bucket)
                .key(key)
                .build()))
            .url()
            .toString())
        .method(HttpMethod.GET)
        .expiresInMinutes(ttl)
        .build();
  }
}
