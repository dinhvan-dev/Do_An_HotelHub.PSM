package com.hotelhub.security.jwt;

import com.hotelhub.security.domain.CustomUserDetails;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SecurityException;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Lớp tiện ích chịu trách nhiệm tạo, phân tích và xác thực JSON Web Token
 * (JWT).
 */
@Slf4j
@Component
public class JwtTokenProvider {

    public static final String TOKEN_TYPE_CLAIM = "tokenType";
    public static final String TOKEN_TYPE_ACCESS = "ACCESS";
    public static final String TOKEN_TYPE_REFRESH = "REFRESH";

    @Value("${jwt.secret}")
    private String jwtSecret;

    @Value("${jwt.access-token-expiration-ms:86400000}") // Mặc định 24h
    private long jwtExpirationMs;

    @Value("${jwt.refresh-token-expiration-ms:604800000}") // Mặc định 7 ngày
    private long refreshExpirationMs;

    private Key key;

    /**
     * Khởi tạo khóa ký HMAC-SHA từ chuỗi jwtSecret sau khi nạp cấu hình
     */
    @PostConstruct
    public void init() {
        byte[] keyBytes = jwtSecret.getBytes(StandardCharsets.UTF_8);
        this.key = Keys.hmacShaKeyFor(keyBytes);
    }

    // =========================================================================
    // 1. TẠO TOKEN (ACCESS TOKEN & REFRESH TOKEN)
    // =========================================================================

    /**
     * Tạo Access Token từ thông tin người dùng đã xác thực
     */
    public String generateAccessToken(Authentication authentication) {
        CustomUserDetails userPrincipal = (CustomUserDetails) authentication.getPrincipal();
        return generateAccessToken(userPrincipal);
    }

    /**
     * Tạo Access Token từ CustomUserDetails (chứa claims userId, email, roles)
     */
    public String generateAccessToken(CustomUserDetails userDetails) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + jwtExpirationMs);

        // Chuyển đổi danh sách quyền sang List<String>
        List<String> roles = userDetails.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toList());

        return Jwts.builder()
                .setSubject(userDetails.getUsername())
                .claim("userId", userDetails.getId().toString())
                .claim("email", userDetails.getEmail())
                .claim("roles", roles)
                .claim(TOKEN_TYPE_CLAIM, TOKEN_TYPE_ACCESS)
                .setIssuedAt(now)
                .setExpiration(expiryDate)
                .signWith(key, SignatureAlgorithm.HS512)
                .compact();
    }

    /**
     * Tạo Refresh Token (chỉ chứa subject username và thời hạn dài hơn)
     */
    public String generateRefreshToken(CustomUserDetails userDetails) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + refreshExpirationMs);

        return Jwts.builder()
                .setSubject(userDetails.getUsername())
                .claim("userId", userDetails.getId().toString())
                .claim(TOKEN_TYPE_CLAIM, TOKEN_TYPE_REFRESH)
                .setIssuedAt(now)
                .setExpiration(expiryDate)
                .signWith(key, SignatureAlgorithm.HS512)
                .compact();
    }

    // =========================================================================
    // 2. TRÍCH XUẤT THÔNG TIN TỪ TOKEN
    // =========================================================================

    /**
     * Lấy username từ JWT
     */
    public String getUsernameFromJwt(String token) {
        return getClaimsFromJwt(token).getSubject();
    }

    /**
     * Lấy userId từ JWT
     */
    public String getUserIdFromJwt(String token) {
        return getClaimsFromJwt(token).get("userId", String.class);
    }

    /**
     * Lấy danh sách Roles từ JWT
     */
    @SuppressWarnings("unchecked")
    public List<String> getRolesFromJwt(String token) {
        return getClaimsFromJwt(token).get("roles", List.class);
    }

    /**
     * Đọc toàn bộ Claims từ token
     */
    private Claims getClaimsFromJwt(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(key)
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

    // =========================================================================
    // 3. XÁC THỰC TOKEN (VALIDATE)
    // =========================================================================

    /**
     * Kiểm tra token có phải Access Token hay không (chặn dùng nhầm Refresh Token gọi API)
     */
    public boolean isAccessToken(String token) {
        String type = getClaimsFromJwt(token).get(TOKEN_TYPE_CLAIM, String.class);
        return TOKEN_TYPE_ACCESS.equals(type);
    }

    /**
     * Kiểm tra token có phải Refresh Token hay không (chặn dùng nhầm Access Token đi refresh)
     */
    public boolean isRefreshToken(String token) {
        String type = getClaimsFromJwt(token).get(TOKEN_TYPE_CLAIM, String.class);
        return TOKEN_TYPE_REFRESH.equals(type);
    }

    /**
     * Kiểm tra tính hợp lệ của token
     */
    public boolean validateToken(String token) {
        try {
            Jwts.parserBuilder().setSigningKey(key).build().parseClaimsJws(token);
            return true;
        } catch (SecurityException | MalformedJwtException e) {
            log.warn("Chữ ký JWT không hợp lệ hoặc token bị sửa đổi: {}", e.getMessage());
        } catch (ExpiredJwtException e) {
            log.warn("Token JWT đã hết hạn: {}", e.getMessage());
        } catch (UnsupportedJwtException e) {
            log.warn("Định dạng Token JWT không được hỗ trợ: {}", e.getMessage());
        } catch (IllegalArgumentException e) {
            log.warn("Chuỗi Token JWT bị rỗng hoặc không đúng: {}", e.getMessage());
        }
        return false;
    }
}