package com.hotelhub.property.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Cấu hình phục vụ tệp ảnh tĩnh đã tải lên cho thư mục ảnh phòng.
 */
@Slf4j
@Configuration
public class PropertyWebConfig implements WebMvcConfigurer {

    @Value("${app.upload.room-image-dir:uploads/rooms}")
    private String roomImageDir;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path uploadPath = Paths.get(roomImageDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(uploadPath);
        } catch (IOException ex) {
            log.warn("[PropertyWebConfig] Không thể khởi tạo thư mục ảnh phòng {}: {}", uploadPath, ex.getMessage());
        }

        String resourceLocation = uploadPath.toUri().toString();
        if (!resourceLocation.endsWith("/")) {
            resourceLocation = resourceLocation + "/";
        }

        registry.addResourceHandler("/uploads/rooms/**")
                .addResourceLocations(resourceLocation)
                .setCachePeriod(3600);
        log.info("[PropertyWebConfig] Phục vụ ảnh phòng tĩnh tại /uploads/rooms/** -> {}", resourceLocation);
    }
}
