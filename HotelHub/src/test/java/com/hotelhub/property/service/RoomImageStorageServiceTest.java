package com.hotelhub.property.service;

import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.property.dto.response.RoomImageUploadResponse;
import com.hotelhub.property.exception.PropertyErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RoomImageStorageServiceTest {

    @TempDir
    Path tempDir;

    // 1×1 WebP fixtures from Modernizr's WebP feature detection.
    private static final String STATIC_WEBP = "UklGRiQAAABXRUJQVlA4IBgAAAAwAQCdASoBAAEAAwA0JaQAA3AA/vuUAAA=";
    private static final String ANIMATED_WEBP = "UklGRlIAAABXRUJQVlA4WAoAAAASAAAAAAAAAAAAQU5JTQYAAAD/////AABBTk1GJgAAAAAAAAAAAAAAAAAAAGQAAABWUDhMDQAAAC8AAAAQBxAREYiI/gcA";

    @Test
    void storeImageAcceptsValidPngAndWritesToDisk() throws Exception {
        RoomImageStorageService service = new RoomImageStorageService(tempDir.toString(), "/hotelhub");
        byte[] png = encodeImage("png");
        MockMultipartFile file = new MockMultipartFile("file", "room-101.png", "image/png", png);

        RoomImageUploadResponse response = service.storeImage(file);

        assertTrue(response.url().startsWith("/hotelhub/uploads/rooms/"));
        assertTrue(response.filename().endsWith(".png"));
        assertEquals("image/png", response.contentType());
        assertEquals(png.length, response.size());
        Path saved = tempDir.resolve(response.filename());
        assertTrue(Files.exists(saved));
        assertArrayEquals(png, Files.readAllBytes(saved));
    }

    @Test
    void storeImageRejectsSpoofedNonImagePayload() {
        RoomImageStorageService service = new RoomImageStorageService(tempDir.toString(), "/hotelhub");
        MockMultipartFile fakeJpg = new MockMultipartFile(
                "file", "evil.jpg", "image/jpeg", "<script>alert(1)</script>".getBytes()
        );

        BusinessException ex = assertThrows(BusinessException.class, () -> service.storeImage(fakeJpg));
        assertEquals(PropertyErrorCode.INVALID_IMAGE_FILE, ex.getErrorCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {STATIC_WEBP, ANIMATED_WEBP})
    void storeImagesBatchSavesMultipleValidImages(String webp) throws IOException {
        RoomImageStorageService service = new RoomImageStorageService(tempDir.toString(), "/hotelhub");
        List<MultipartFile> files = List.of(
                new MockMultipartFile("files", "a.jpg", "image/jpeg", encodeImage("jpg")),
                new MockMultipartFile("files", "b.webp", "image/webp", Base64.getDecoder().decode(webp)),
                new MockMultipartFile("files", "c.gif", "image/gif", encodeImage("gif"))
        );

        List<RoomImageUploadResponse> responses = service.storeImages(files);

        assertEquals(3, responses.size());
        assertTrue(responses.get(0).filename().endsWith(".jpg"));
        assertTrue(responses.get(1).filename().endsWith(".webp"));
        assertTrue(responses.get(2).filename().endsWith(".gif"));
        for (RoomImageUploadResponse response : responses) {
            assertTrue(Files.exists(tempDir.resolve(response.filename())));
        }
    }

    @Test
    void storeImagesBatchFailsFastWithoutPersistingIfAnyFileInvalid() throws Exception {
        RoomImageStorageService service = new RoomImageStorageService(tempDir.toString(), "/hotelhub");
        List<MultipartFile> files = List.of(
                new MockMultipartFile("files", "good.png", "image/png", encodeImage("png")),
                new MockMultipartFile("files", "bad.png", "image/png", Arrays.copyOf(encodeImage("png"), 12))
        );

        BusinessException ex = assertThrows(BusinessException.class, () -> service.storeImages(files));
        assertEquals(PropertyErrorCode.INVALID_IMAGE_FILE, ex.getErrorCode());
        try (var entries = Files.list(tempDir)) {
            assertEquals(0, entries.count());
        }
    }

    @Test
    void storeImageRejectsPngWithoutPixelData() throws IOException {
        RoomImageStorageService service = new RoomImageStorageService(tempDir.toString(), "/hotelhub");
        byte[] png = encodeImage("png");
        byte[] withoutImageData = Arrays.copyOf(png, 33 + 12);
        System.arraycopy(png, png.length - 12, withoutImageData, 33, 12);
        MockMultipartFile file = new MockMultipartFile("file", "missing-pixels.png", "image/png", withoutImageData);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.storeImage(file));

        assertEquals(PropertyErrorCode.INVALID_IMAGE_FILE, ex.getErrorCode());
    }

    @Test
    void storeImagesRejectsBatchOverTotalLimitBeforeOpeningFiles() throws IOException {
        RoomImageStorageService service = new RoomImageStorageService(tempDir.toString(), "/hotelhub");
        MultipartFile image = mock(MultipartFile.class);
        when(image.getSize()).thenReturn(RoomImageStorageService.MAX_FILE_SIZE_BYTES);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.storeImages(Collections.nCopies(6, image)));

        assertEquals(PropertyErrorCode.IMAGE_BATCH_TOO_LARGE, ex.getErrorCode());
        verify(image, never()).getInputStream();
    }

    @Test
    void storeImagesRemovesFilesWhenSecondWriteFails() throws IOException {
        RoomImageStorageService service = new RoomImageStorageService(tempDir.toString(), "/hotelhub");
        byte[] png = encodeImage("png");
        MultipartFile failingImage = mock(MultipartFile.class);
        when(failingImage.getSize()).thenReturn((long) png.length);
        when(failingImage.getInputStream())
                .thenReturn(new ByteArrayInputStream(png))
                .thenThrow(new IOException("Temporary source became unavailable"));
        List<MultipartFile> files = List.of(new MockMultipartFile("files", "a.png", "image/png", png), failingImage);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.storeImages(files));

        assertEquals(PropertyErrorCode.IMAGE_STORAGE_FAILED, ex.getErrorCode());
        try (var entries = Files.list(tempDir)) {
            assertEquals(0, entries.count());
        }
    }

    private static byte[] encodeImage(String format) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), format, bytes));
        return bytes.toByteArray();
    }
}
