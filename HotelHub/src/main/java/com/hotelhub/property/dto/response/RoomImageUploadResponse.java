package com.hotelhub.property.dto.response;

public record RoomImageUploadResponse(
        String url,
        String filename,
        String contentType,
        long size
) {
}
