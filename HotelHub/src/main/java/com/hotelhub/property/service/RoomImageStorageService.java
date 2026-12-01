package com.hotelhub.property.service;

import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.property.dto.response.RoomImageUploadResponse;
import com.hotelhub.property.exception.PropertyErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Service
public class RoomImageStorageService {

    public static final long MAX_FILE_SIZE_BYTES = 10L * 1024 * 1024;
    public static final long MAX_BATCH_SIZE_BYTES = 50L * 1024 * 1024;
    public static final int MAX_BATCH_FILES = 10;
    private static final long MAX_IMAGE_PIXELS = 50_000_000L;
    private static final byte[] PNG_END = {0, 0, 0, 0, 'I', 'E', 'N', 'D', (byte) 0xAE, 0x42, 0x60, (byte) 0x82};

    private final Path uploadRoot;
    private final String publicUrlPrefix;

    public RoomImageStorageService(
            @Value("${app.upload.room-image-dir:uploads/rooms}") String roomImageDir,
            @Value("${server.servlet.context-path:/hotelhub}") String contextPath
    ) {
        this.uploadRoot = Paths.get(roomImageDir).toAbsolutePath().normalize();
        String normalizedContext = (contextPath == null || contextPath.isBlank() || "/".equals(contextPath.trim()))
                ? ""
                : (contextPath.trim().startsWith("/") ? contextPath.trim() : "/" + contextPath.trim());
        if (normalizedContext.endsWith("/")) {
            normalizedContext = normalizedContext.substring(0, normalizedContext.length() - 1);
        }
        this.publicUrlPrefix = normalizedContext + "/uploads/rooms/";
    }

    public RoomImageUploadResponse storeImage(MultipartFile file) {
        return storeImages(Collections.singletonList(file)).getFirst();
    }

    public List<RoomImageUploadResponse> storeImages(List<MultipartFile> files) {
        if (files == null || files.isEmpty()) {
            throw new BusinessException(PropertyErrorCode.INVALID_IMAGE_FILE, "Vui lòng chọn ít nhất một tệp ảnh để tải lên");
        }
        if (files.size() > MAX_BATCH_FILES) {
            throw new BusinessException(
                    PropertyErrorCode.INVALID_IMAGE_FILE,
                    "Chỉ có thể tải lên tối đa " + MAX_BATCH_FILES + " ảnh mỗi lần"
            );
        }

        long totalBytes = 0;
        for (MultipartFile file : files) {
            if (file == null || file.isEmpty()) {
                throw new BusinessException(PropertyErrorCode.INVALID_IMAGE_FILE, "Tệp ảnh trống hoặc chưa được chọn");
            }
            if (file.getSize() > MAX_FILE_SIZE_BYTES) {
                throw new BusinessException(PropertyErrorCode.IMAGE_FILE_TOO_LARGE);
            }
            totalBytes += file.getSize();
        }
        if (totalBytes > MAX_BATCH_SIZE_BYTES) {
            throw new BusinessException(PropertyErrorCode.IMAGE_BATCH_TOO_LARGE);
        }

        List<DetectedImage> detectedImages = files.stream().map(this::validateAndDetect).toList();
        return persistImages(files, detectedImages);
    }

    private DetectedImage validateAndDetect(MultipartFile file) {
        try (InputStream source = file.getInputStream(); ImageInputStream input = new MemoryCacheImageInputStream(source)) {
            byte[] header = new byte[12];
            input.readFully(header);
            DetectedImage detected = detectByMagicBytes(header);
            if (detected == null || !hasCompleteContainer(input, file.getSize(), detected.extension())) {
                throw new BusinessException(PropertyErrorCode.INVALID_IMAGE_FILE);
            }

            input.seek(0);
            validateImageData(input, detected);
            return detected;
        } catch (BusinessException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            log.debug("[RoomImageStorage] Không thể giải mã tệp ảnh tải lên", ex);
            throw new BusinessException(PropertyErrorCode.INVALID_IMAGE_FILE);
        }
    }

    private boolean hasCompleteContainer(ImageInputStream input, long size, String extension) throws IOException {
        return switch (extension) {
            case "png" -> {
                byte[] end = new byte[PNG_END.length];
                input.seek(size - end.length);
                input.readFully(end);
                yield Arrays.equals(PNG_END, end);
            }
            case "gif" -> {
                input.seek(size - 1);
                yield input.read() == 0x3B;
            }
            case "webp" -> {
                input.seek(4);
                long riffSize = Integer.toUnsignedLong(Integer.reverseBytes(input.readInt()));
                yield riffSize + 8 == size;
            }
            default -> true;
        };
    }

    private void validateImageData(ImageInputStream input, DetectedImage detected) throws IOException {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByMIMEType(detected.contentType());
        if (!readers.hasNext()) {
            log.error("[RoomImageStorage] Thiếu bộ giải mã {}", detected.contentType());
            throw new BusinessException(PropertyErrorCode.IMAGE_STORAGE_FAILED);
        }

        ImageReader reader = readers.next();
        try {
            AtomicBoolean decodeWarning = new AtomicBoolean();
            reader.addIIOReadWarningListener((ignored, warning) -> decodeWarning.set(true));
            reader.setInput(input, true, true);

            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            if (width <= 0 || height <= 0) {
                throw new BusinessException(PropertyErrorCode.INVALID_IMAGE_FILE);
            }
            if ((long) width * height > MAX_IMAGE_PIXELS) {
                throw new BusinessException(PropertyErrorCode.INVALID_IMAGE_FILE, "Ảnh không được vượt quá 50 megapixel");
            }
            reader.read(0).flush();
            if (decodeWarning.get()) {
                throw new BusinessException(PropertyErrorCode.INVALID_IMAGE_FILE);
            }
        } finally {
            reader.dispose();
        }
    }

    private List<RoomImageUploadResponse> persistImages(List<MultipartFile> files, List<DetectedImage> detectedImages) {
        List<Path> savedPaths = new ArrayList<>(files.size());
        List<RoomImageUploadResponse> responses = new ArrayList<>(files.size());
        Path tempFile = null;
        try {
            Files.createDirectories(uploadRoot);
            for (int i = 0; i < files.size(); i++) {
                MultipartFile file = files.get(i);
                DetectedImage detected = detectedImages.get(i);
                String filename = UUID.randomUUID() + "." + detected.extension();
                Path targetPath = uploadRoot.resolve(filename);

                tempFile = Files.createTempFile(uploadRoot, ".room-image-", ".tmp");
                try (InputStream in = file.getInputStream()) {
                    Files.copy(in, tempFile, StandardCopyOption.REPLACE_EXISTING);
                }
                Files.move(tempFile, targetPath);
                savedPaths.add(targetPath);
                tempFile = null;

                responses.add(new RoomImageUploadResponse(publicUrlPrefix + filename, filename, detected.contentType(), file.getSize()));
            }
        } catch (IOException | RuntimeException ex) {
            if (tempFile != null) {
                deleteAfterFailure(tempFile);
            }
            savedPaths.forEach(this::deleteAfterFailure);
            log.error("[RoomImageStorage] Lỗi khi lưu tệp ảnh phòng", ex);
            throw new BusinessException(PropertyErrorCode.IMAGE_STORAGE_FAILED);
        }
        log.info("[RoomImageStorage] Đã lưu {} ảnh phòng", responses.size());
        return responses;
    }

    private void deleteAfterFailure(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException | SecurityException ex) {
            log.warn("[RoomImageStorage] Không thể dọn tệp {} sau lỗi lưu ảnh", path, ex);
        }
    }

    private DetectedImage detectByMagicBytes(byte[] b) {
        if ((b[0] & 0xFF) == 0xFF
                && (b[1] & 0xFF) == 0xD8
                && (b[2] & 0xFF) == 0xFF) {
            return new DetectedImage("jpg", "image/jpeg");
        }
        if ((b[0] & 0xFF) == 0x89
                && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return new DetectedImage("png", "image/png");
        }
        if (b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8'
                && (b[4] == '7' || b[4] == '9') && b[5] == 'a') {
            return new DetectedImage("gif", "image/gif");
        }
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return new DetectedImage("webp", "image/webp");
        }
        return null;
    }

    private record DetectedImage(String extension, String contentType) {
    }
}
