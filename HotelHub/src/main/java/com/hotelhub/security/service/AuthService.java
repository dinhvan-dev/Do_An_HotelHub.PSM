package com.hotelhub.security.service;

import com.hotelhub.security.dto.request.LoginRequest;
import com.hotelhub.security.dto.request.RefreshTokenRequest;
import com.hotelhub.security.dto.request.RegisterRequest;
import com.hotelhub.security.dto.response.AuthResponse;

/**
 * Giao diện nghiệp vụ xác thực tài khoản người dùng.
 */
public interface AuthService {

    /**
     * Xác thực đăng nhập và trả về cặp Token kèm thông tin người dùng
     */
    AuthResponse login(LoginRequest request);

    /**
     * Đăng ký tài khoản khách hàng mới (mặc định gán quyền GUEST)
     */
    AuthResponse register(RegisterRequest request);

    /**
     * Cấp mới Access Token từ Refresh Token còn hạn
     */
    AuthResponse refreshToken(RefreshTokenRequest request);
}