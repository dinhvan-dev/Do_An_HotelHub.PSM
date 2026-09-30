package com.hotelhub.security.dto.response;

import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.UserStatus;
import lombok.*;

import java.util.Set;
import java.util.UUID;

/**
 * DTO thuần túy mang dữ liệu người dùng trả về cho Client.
 * Hoàn toàn độc lập với cấu trúc cơ sở dữ liệu (Domain Entity).
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserResponse {

    private UUID id;
    private String username;
    private String email;
    private String fullName;
    private String phoneNumber;
    private UserStatus status;
    private Set<Role> roles;
}