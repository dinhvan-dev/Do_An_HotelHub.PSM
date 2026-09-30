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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
@Slf4j
@Component
@RequiredArgsConstructor
public class CustomAccessDeniedHandler implements AccessDeniedHandler {
    private final ObjectMapper objectMapper;

    @Override
    public void handle(HttpServletRequest request,
                       HttpServletResponse response,
                       AccessDeniedException accessDeniedException)
            throws IOException, ServletException {
        log.warn("Truy cập bị từ chối do không đủ quyền (403 Forbidden) tại URI [{}]: {}",
                request.getRequestURI(), accessDeniedException.getMessage());
        // Thiết lập mã HTTP 403 và Header định dạng JSON UTF-8
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        // Sử dụng ErrorCode.UNAUTHORIZED (Code: 1102) từ module common
        ApiResponse<Void> apiResponse = ApiResponse.error(SecurityErrorCode.UNAUTHORIZED);
        // Ghi dữ liệu JSON ra response body
        response.getWriter().write(objectMapper.writeValueAsString(apiResponse));
        response.getWriter().flush();
    }
}
