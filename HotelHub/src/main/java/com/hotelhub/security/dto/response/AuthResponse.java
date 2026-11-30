package com.hotelhub.security.dto.response;

import lombok.*;

import java.util.List;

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

    private String userId;
    private String username;
    private String email;
    private String fullName;
    private String phoneNumber;
    private List<String> roles;
}