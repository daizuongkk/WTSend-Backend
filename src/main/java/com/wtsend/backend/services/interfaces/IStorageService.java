package com.wtsend.backend.services.interfaces;

import java.nio.file.Path;
import java.time.Duration;

import org.springframework.stereotype.Service;

import com.wtsend.backend.dto.ObjectMetadata;
import com.wtsend.backend.dto.PresignedUrl;

@Service
public interface IStorageService {

  PresignedUrl presignGet(String key, Duration ttl);

  PresignedUrl presignPut(
      String key,
      String contentType,
      long contentLength,
      Duration ttl);

  ObjectMetadata headObject(String key);

  byte[] getObject(String key);

  byte[] getObjectRange(String key, long start, long end);

  void putObject(String key, byte[] content, String contentType);

  void downloadObject(String key, Path destination);

  void deleteObject(String key);
}