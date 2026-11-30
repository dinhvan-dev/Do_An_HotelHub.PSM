package com.hotelhub.security.service;

import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.security.domain.CustomUserDetails;
import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.User;
import com.hotelhub.security.domain.UserStatus;
import com.hotelhub.security.dto.request.LoginRequest;
import com.hotelhub.security.dto.request.RefreshTokenRequest;
import com.hotelhub.security.dto.request.RegisterRequest;
import com.hotelhub.security.dto.response.AuthResponse;
import com.hotelhub.security.exception.SecurityErrorCode;
import com.hotelhub.security.jwt.JwtTokenProvider;
import com.hotelhub.security.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Hiện thực chi tiết các nghiệp vụ xác thực và cấp phát JWT Token.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;

    @Override
    public AuthResponse login(LoginRequest request) {
        try {
            // Spring Security tự động gọi CustomUserDetailsService và so sánh BCrypt mật khẩu
            Authentication authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(
                            request.getUsername(),
                            request.getPassword()
                    )
            );

            CustomUserDetails userDetails = (CustomUserDetails) authentication.getPrincipal();

            // Sinh cặp Token
            String accessToken = jwtTokenProvider.generateAccessToken(userDetails);
            String refreshToken = jwtTokenProvider.generateRefreshToken(userDetails);

            return buildAuthResponse(userDetails, accessToken, refreshToken);

        } catch (BadCredentialsException ex) {
            throw new BusinessException(SecurityErrorCode.INVALID_CREDENTIALS);
        } catch (LockedException ex) {
            throw new BusinessException(SecurityErrorCode.ACCOUNT_LOCKED);
        } catch (DisabledException ex) {
            throw new BusinessException(SecurityErrorCode.ACCOUNT_DISABLED);
        }
    }

    // =========================================================================
    // 2. ĐĂNG KÝ KHÁCH HÀNG MỚI (REGISTER)
    // =========================================================================

    @Override
    @Transactional
    public AuthResponse register(RegisterRequest request) {
        // Kiểm tra trùng username hoặc email
        if (userRepository.existsByUsername(request.getUsername())) {
            throw new BusinessException(SecurityErrorCode.USER_ALREADY_EXISTS, "Tên đăng nhập đã được sử dụng");
        }
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new BusinessException(SecurityErrorCode.USER_ALREADY_EXISTS, "Địa chỉ email đã được đăng ký");
        }

        // Tạo tài khoản khách hàng (Mặc định quyền GUEST)
        User user = new User();
        user.setUsername(request.getUsername());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setEmail(request.getEmail());
        user.setFullName(request.getFullName());
        user.setPhoneNumber(request.getPhoneNumber() != null && !request.getPhoneNumber().isBlank()
                ? request.getPhoneNumber().trim()
                : null);
        user.setStatus(UserStatus.ACTIVE);
        user.setRoles(Set.of(Role.GUEST));

        User savedUser = userRepository.save(user);
        CustomUserDetails userDetails = CustomUserDetails.build(savedUser);

        // Sinh token tự động đăng nhập luôn sau khi đăng ký
        String accessToken = jwtTokenProvider.generateAccessToken(userDetails);
        String refreshToken = jwtTokenProvider.generateRefreshToken(userDetails);

        log.info(">>> Khách hàng mới đăng ký tài khoản thành công: [{}]", savedUser.getUsername());
        return buildAuthResponse(userDetails, accessToken, refreshToken);
    }

    // =========================================================================
    // 3. CẤP LẠI TOKEN (REFRESH TOKEN)
    // =========================================================================

    @Override
    @Transactional(readOnly = true)
    public AuthResponse refreshToken(RefreshTokenRequest request) {
        String refreshToken = request.getRefreshToken();

        // Thẩm định tính hợp lệ và đúng loại Refresh Token (chặn dùng Access Token để refresh)
        if (!jwtTokenProvider.validateToken(refreshToken) || !jwtTokenProvider.isRefreshToken(refreshToken)) {
            throw new BusinessException(SecurityErrorCode.INVALID_TOKEN, "Refresh token không hợp lệ hoặc đã hết hạn");
        }

        // Lấy username và kiểm tra lại trạng thái tài khoản trong DB
        String username = jwtTokenProvider.getUsernameFromJwt(refreshToken);
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new BusinessException(SecurityErrorCode.USER_NOT_FOUND));

        if (!user.isActive()) {
            throw new BusinessException(SecurityErrorCode.ACCOUNT_DISABLED, "Tài khoản không còn hoạt động");
        }

        CustomUserDetails userDetails = CustomUserDetails.build(user);

        // Cấp mới cặp token
        String newAccessToken = jwtTokenProvider.generateAccessToken(userDetails);
        String newRefreshToken = jwtTokenProvider.generateRefreshToken(userDetails);

        return buildAuthResponse(userDetails, newAccessToken, newRefreshToken);
    }

    // =========================================================================
    // HELPER: ĐÓNG GÓI AUTH RESPONSE
    // =========================================================================

    private AuthResponse buildAuthResponse(CustomUserDetails userDetails, String accessToken, String refreshToken) {
        List<String> roles = userDetails.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toList());

        return AuthResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .tokenType("Bearer")
                .userId(userDetails.getId())
                .username(userDetails.getUsername())
                .email(userDetails.getEmail())
                .fullName(userDetails.getFullName())
                .phoneNumber(userDetails.getPhoneNumber())
                .roles(roles)
                .build();
    }
}