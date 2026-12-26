package com.wtsend.backend.services.interfaces;

import java.util.UUID;

import com.wtsend.backend.dto.PresignedUrl;
import com.wtsend.backend.dto.request.InitUploadRequest;
import com.wtsend.backend.dto.response.InitUploadResponse;
import com.wtsend.backend.dto.response.MediaResponse;
import com.wtsend.backend.model.Media;

public interface IMediaService {
  public InitUploadResponse initUpload(String userId, InitUploadRequest request);

  MediaResponse completeUpload(String userId, UUID id);

  Media getSendable(String userId, UUID mediaId);

  PresignedUrl presignDownload(Media media);

  MediaResponse get(String userId, UUID id);

  Media getSendableForUpdate(String userId, UUID mediaId);

}
