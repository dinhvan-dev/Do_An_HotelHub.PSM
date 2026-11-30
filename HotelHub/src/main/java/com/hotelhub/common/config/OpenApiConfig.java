package com.hotelhub.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Cấu hình Swagger / OpenAPI 3 cho HotelHub PMS với xác thực Bearer JWT.
 * Truy cập tại: /hotelhub/swagger-ui.html
 */
@Configuration
public class OpenApiConfig {

    private static final String SECURITY_SCHEME_NAME = "bearerAuth";

    @Bean
    public OpenAPI hotelHubOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("HotelHub PMS API")
                        .version("v1.0")
                        .description("Tài liệu REST API cho Hệ thống Quản lý Khách sạn & Nghỉ dưỡng HotelHub PMS.")
                        .contact(new Contact()
                                .name("HotelHub Engineering")
                                .email("admin@hotelhub.com")))
                .addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME_NAME))
                .components(new Components()
                        .addSecuritySchemes(SECURITY_SCHEME_NAME, new SecurityScheme()
                                .name(SECURITY_SCHEME_NAME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Nhập Access Token JWT nhận được từ POST /api/auth/login (không cần gõ tiền tố Bearer).")));
    }
}

