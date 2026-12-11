package com.wtsend.backend.listener;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Instant;

import javax.imageio.ImageIO;

import org.apache.tika.Tika;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.wtsend.backend.event.MediaUploadedEvent;
import com.wtsend.backend.model.Media;
import com.wtsend.backend.model.enums.MediaStatus;
import com.wtsend.backend.repository.MediaRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.coobird.thumbnailator.Thumbnails;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

@Component
@RequiredArgsConstructor
@Slf4j
public class MediaUploadedListener {
  private static final int THUMB_MAX_SIZE = 720; // Tăng từ 320 lên 720px cạnh dài nhất
  private static final float THUMB_QUALITY = 0.82f;

  private final MediaRepository repo;
  private final S3Client s3;
  private final Tika tika;

  @Value("${aws.s3.bucket-name}")
  private String bucket;

  @Async
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void onUploaded(MediaUploadedEvent e) {
    Media m = repo.findById(e.mediaId()).orElse(null);
    if (m == null || m.getStatus() != MediaStatus.PROCESSING) {
      return;
    }

    try {
      byte[] head = s3.getObjectAsBytes(b -> b.bucket(bucket)
          .key(m.getStorageKey()).range("bytes=0-8191")).asByteArray();
      if (!tika.detect(head).equals(m.getContentType())) {
        fail(m, "CONTENT_MISMATCH");
        return;
      }

      if (m.getContentType().startsWith("image/")) {
        byte[] full = s3.getObjectAsBytes(b -> b.bucket(bucket)
            .key(m.getStorageKey())).asByteArray();
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(full));
        if (img == null) {
          fail(m, "INVALID_IMAGE");
          return;
        }

        m.setWidth(img.getWidth());
        m.setHeight(img.getHeight());

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Thumbnails.of(img)
            .size(THUMB_MAX_SIZE, THUMB_MAX_SIZE) // Fit theo tỷ lệ gốc, không bóp méo
            .outputQuality(THUMB_QUALITY)
            .outputFormat("jpg")
            .toOutputStream(out);

        String thumbKey = m.getStorageKey().replaceFirst("^media/", "thumb/") + ".jpg";
        s3.putObject(b -> b.bucket(bucket).key(thumbKey).contentType("image/jpeg"),
            RequestBody.fromBytes(out.toByteArray()));
        m.setThumbnailKey(thumbKey);
      }

      m.setStatus(MediaStatus.READY);
      m.setUpdatedAt(Instant.now());
      repo.save(m);
    } catch (Exception ex) {
      log.error("process media {} failed", m.getId(), ex);
      fail(m, "PROCESS_ERROR");
    }
  }

  private void fail(Media m, String reason) {
    m.setStatus(MediaStatus.FAILED);
    m.setFailReason(reason);
    m.setUpdatedAt(Instant.now());
    repo.save(m);
  }
}