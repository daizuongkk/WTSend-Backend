package com.wtsend.backend.services.interfaces;

import java.time.Duration;

import org.springframework.stereotype.Service;

import com.wtsend.backend.dto.response.PresignedUrlResponse;

@Service
public interface IStorageService {
  PresignedUrlResponse presignGet(String key, Duration ttl);

}
