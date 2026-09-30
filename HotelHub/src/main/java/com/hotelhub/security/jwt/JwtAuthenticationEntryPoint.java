package com.hotelhub.security.jwt;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.security.exception.SecurityErrorCode;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationEntryPoint implements AuthenticationEntryPoint {
    private final ObjectMapper objectMapper;

    @Override
    public void commence(HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException)
            throws IOException, ServletException {
        log.warn("Truy cập chưa được xác thực (401 Unauthorized) tại URI [{}]: {}",
                request.getRequestURI(), authException.getMessage());
        // Thiết lập mã HTTP 401 và Header định dạng JSON UTF-8
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        // Sử dụng ErrorCode.UNAUTHENTICATED (Code: 1101) từ module common
        ApiResponse<Void> apiResponse = ApiResponse.error(SecurityErrorCode.UNAUTHENTICATED);
        // Ghi dữ liệu JSON ra response body
        response.getWriter().write(objectMapper.writeValueAsString(apiResponse));
        response.getWriter().flush();
    }
}
