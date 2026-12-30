package com.synix.uwait_backend.service;

import com.synix.uwait_backend.util.ResilienceHelper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class FileStorageServiceImpl implements FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(FileStorageServiceImpl.class);

    private final S3Client s3Client;

    @Value("${cloudflare.r2.bucket}")
    private String bucket;

    @Value("${cloudflare.r2.public-url}")
    private String publicUrl; // https://pub-xxxx.r2.dev

    /** An upper limit for every stored picture; each page applies its own, smaller limit first. */
    private static final long MAX_STORED_IMAGE_BYTES = 10L * 1024 * 1024;

    @Override
    public String store(MultipartFile file, String folder, String shopCode) {

        try {
            if (file == null || file.isEmpty()) {
                throw new IllegalArgumentException("File is empty");
            }
            // every picture stored here must really be a picture (not a renamed file or an SVG with a script)
            com.synix.uwait_backend.util.ImageUploadValidator.validate(file, MAX_STORED_IMAGE_BYTES, true, "Image");

            String originalName = file.getOriginalFilename();
            String extension = "";
            if (originalName != null && originalName.contains(".")) {
                extension = originalName.substring(originalName.lastIndexOf(".")).toLowerCase();
            }

            String contentType = file.getContentType();
            boolean isGif = extension.equalsIgnoreCase(".gif") ||
                           (contentType != null && contentType.toLowerCase().contains("gif"));

            if (isGif) {
                contentType = "image/gif";
                if (extension.isEmpty() || !extension.equalsIgnoreCase(".gif")) {
                    extension = ".gif";
                }
            } else if (extension.equalsIgnoreCase(".png") || (contentType != null && contentType.toLowerCase().contains("png"))) {
                contentType = "image/png";
                if (extension.isEmpty()) extension = ".png";
            } else if (extension.equalsIgnoreCase(".webp") || (contentType != null && contentType.toLowerCase().contains("webp"))) {
                contentType = "image/webp";
                if (extension.isEmpty()) extension = ".webp";
            } else if (extension.equalsIgnoreCase(".svg") || (contentType != null && contentType.toLowerCase().contains("svg"))) {
                contentType = "image/svg+xml";
                if (extension.isEmpty()) extension = ".svg";
            } else {
                contentType = "image/jpeg";
                if (extension.isEmpty()) extension = ".jpg";
            }

            String key = folder + "/" + shopCode + "/" + System.currentTimeMillis() + extension;

            log.debug("Starting R2 upload: name={}, size={} bytes, type={}, key={}",
                    originalName, file.getSize(), contentType, key);

            PutObjectRequest request = PutObjectRequest.builder()
                    .bucket(bucket)
                    .key(key)
                    .contentType(contentType)
                    .build();

            byte[] fileBytes = file.getBytes();
            ResilienceHelper.executeWithResilience(
                    "cloudflare-r2",
                    "putObject",
                    3,
                    300L,
                    () -> s3Client.putObject(request, RequestBody.fromBytes(fileBytes))
            );

            String finalUrl = publicUrl + "/" + key;
            log.info("R2 upload succeeded: key={}", key);
            return finalUrl;

        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to upload file to Cloudflare R2: {}", e.getMessage(), e);
            throw new RuntimeException("File storage service is temporarily unavailable. Please try again shortly.", e);
        }
    }

    @Override
    public String storePaymentScreenshot(MultipartFile file, Long orderId) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("File is empty");
        }

        try {
            byte[] bytes = file.getBytes();
            String key = "payments/order_" + orderId;

            try {
                PutObjectRequest request = PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .contentType(file.getContentType())
                        .build();

                s3Client.putObject(
                        request,
                        RequestBody.fromBytes(bytes)
                );

                return publicUrl + "/" + key;
            } catch (Exception s3Ex) {
                log.warn("R2/S3 payment screenshot upload failed for orderId={}; falling back to local uploads: {}",
                        orderId, s3Ex.getMessage());

                String originalName = file.getOriginalFilename();
                String ext = (originalName != null && originalName.contains("."))
                        ? originalName.substring(originalName.lastIndexOf("."))
                        : ".png";
                String filename = "order_" + orderId + ext;

                Path dir = Paths.get("uploads", "payments");
                Files.createDirectories(dir);
                Path filePath = dir.resolve(filename);
                Files.write(filePath, bytes);

                return "/uploads/payments/" + filename;
            }
        } catch (Exception e) {
            log.error("Payment screenshot upload failed for orderId={}: {}", orderId, e.getMessage(), e);
            throw new RuntimeException("Payment screenshot upload failed", e);
        }
    }

    @Override
    public String storeProductImage(
            MultipartFile file,
            String shopCode,
            Long productId,
            int index
    ) {

        try {
            if (file == null || file.isEmpty()) {
                throw new IllegalArgumentException("File is empty");
            }
            if (file.getSize() > 5L * 1024 * 1024) {
                throw new IllegalArgumentException("Product image must be 5 MB or smaller");
            }

            byte[] imageBytes = file.getBytes();
            String detectedType = detectProductImageType(imageBytes);
            if (detectedType == null) {
                throw new IllegalArgumentException("Invalid image file. Only JPG, PNG, GIF, or WEBP images are allowed");
            }

            // ✅ Extract extension
            String originalName = file.getOriginalFilename();
            String extension = "";

            if (originalName != null && originalName.contains(".")) {
                extension = originalName.substring(originalName.lastIndexOf("."));
            }
            if (extension.isEmpty()) {
                extension = switch (detectedType) {
                    case "image/png" -> ".png";
                    case "image/gif" -> ".gif";
                    case "image/webp" -> ".webp";
                    default -> ".jpg";
                };
            }

            // ✅ Proper key with extension
            String key = "products/" + shopCode + "/" + productId +
                    "/" + shopCode + "_" + productId + "_" + index + extension;

            PutObjectRequest request = PutObjectRequest.builder()
                    .bucket(bucket)
                    .key(key)
                    .contentType(detectedType) // VERY IMPORTANT
                    .build();

            // Send as bytes (re-readable). A one-shot stream cannot be re-read by the
            // storage client when it signs or retries, which made the upload fail.
            s3Client.putObject(request, RequestBody.fromBytes(imageBytes));

            return publicUrl + "/" + key;

        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.error("Product image upload to storage failed: {}", e.toString(), e);
            throw new RuntimeException("Product upload failed", e);
        }
    }

    private String detectProductImageType(byte[] bytes) {
        if (bytes == null || bytes.length < 12) return null;
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            return "image/png";
        }
        // JPEG: FF D8 FF
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        // GIF: GIF87a / GIF89a
        if (bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == '8') {
            return "image/gif";
        }
        // WEBP: RIFF....WEBP
        if (bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    @Override
    public void delete(String fileUrl) {
        try {
            if (fileUrl == null || fileUrl.isBlank()) return;

            String cleanPublic = publicUrl != null ? publicUrl.replaceAll("/+$", "") : "";
            String key = fileUrl;
            if (!cleanPublic.isEmpty() && key.startsWith(cleanPublic + "/")) {
                key = key.substring(cleanPublic.length() + 1);
            } else if (!cleanPublic.isEmpty() && key.contains(cleanPublic)) {
                key = key.substring(key.indexOf(cleanPublic) + cleanPublic.length());
                if (key.startsWith("/")) {
                    key = key.substring(1);
                }
            } else if (key.contains("banners/")) {
                key = key.substring(key.indexOf("banners/"));
            } else if (key.contains("logos/")) {
                key = key.substring(key.indexOf("logos/"));
            } else if (key.contains("products/")) {
                key = key.substring(key.indexOf("products/"));
            }

            log.debug("Deleting R2 object key={}", key);

            DeleteObjectRequest request = DeleteObjectRequest.builder()
                    .bucket(bucket)
                    .key(key)
                    .build();

            s3Client.deleteObject(request);
            log.info("Deleted R2 object key={}", key);

        } catch (Exception e) {
            log.warn("Failed to delete previous file from R2: {}", e.getMessage());
        }
    }
}
