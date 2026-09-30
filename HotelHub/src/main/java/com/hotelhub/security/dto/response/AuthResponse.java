package com.hotelhub.security.dto.response;

import lombok.*;

import java.util.List;
import java.util.UUID;

/**
 * DTO trả về kết quả xác thực thành công (Đăng nhập / Đăng ký / Refresh Token).
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthResponse {

    private String accessToken;
    private String refreshToken;

    @Builder.Default
    private String tokenType = "Bearer";

    private UUID userId;
    private String username;
    private String email;
    private String fullName;
    private List<String> roles;
}