package com.hotelhub.security.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Lớp Adapter hiện thực giao diện UserDetails của Spring Security,
 * chuyển đổi từ User Entity sang đối tượng Principal phục vụ xác thực và cấp quyền.
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CustomUserDetails implements UserDetails {

    private String id;
    private String username;
    private String email;
    private String fullName;
    private String phoneNumber;

    @JsonIgnore
    private String password;

    private UserStatus status;
    private boolean deleted;

    private Collection<? extends GrantedAuthority> authorities;

    /**
     * Phương thức tĩnh chuyển đổi (Factory Method) từ User Entity sang CustomUserDetails
     */
    public static CustomUserDetails build(User user) {
        // Ánh xạ danh sách Role sang SimpleGrantedAuthority (VD: "ROLE_ADMIN", "ROLE_RECEPTIONIST")
        List<GrantedAuthority> authorities = user.getRoles().stream()
                .map(role -> new SimpleGrantedAuthority(role.getAuthority()))
                .collect(Collectors.toList());

        return CustomUserDetails.builder()
                .id(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .phoneNumber(user.getPhoneNumber())
                .password(user.getPassword())
                .status(user.getStatus())
                .deleted(user.isDeleted())
                .authorities(authorities)
                .build();
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return username;
    }

    /**
     * Tài khoản chưa hết hạn
     */
    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    /**
     * Tài khoản không bị khóa (Kiểm tra trạng thái khác LOCKED)
     */
    @Override
    public boolean isAccountNonLocked() {
        return !UserStatus.LOCKED.equals(this.status);
    }

    /**
     * Mật khẩu/Thông tin chứng thực chưa hết hạn
     */
    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    /**
     * Tài khoản có đang được kích hoạt và không bị xóa mềm hay không
     */
    @Override
    public boolean isEnabled() {
        return UserStatus.ACTIVE.equals(this.status) && !this.deleted;
    }
}