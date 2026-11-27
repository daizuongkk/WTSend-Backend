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
  private final MediaRepository repo;
  private final S3Client s3;
  private final Tika tika = new Tika();

  @Value("${aws.s3.bucket-name}")
  private String bucket;

  @Async
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void onUploaded(MediaUploadedEvent e) {
    Media m = repo.findById(e.mediaId()).orElse(null); // chỉnh tên accessor theo record của bạn
    if (m == null || m.getStatus() != MediaStatus.PROCESSING)
      return;

    try {
      // 1. Magic bytes: đọc 8KB đầu, xác định loại THẬT của file
      byte[] head = s3.getObjectAsBytes(b -> b.bucket(bucket)
          .key(m.getStorageKey()).range("bytes=0-8191")).asByteArray();
      if (!tika.detect(head).equals(m.getContentType())) {
        fail(m, "CONTENT_MISMATCH");
        return;
      }

      // 2. Ảnh: lấy kích thước + tạo thumbnail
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
        Thumbnails.of(img).size(320, 320).outputFormat("jpg").toOutputStream(out);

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