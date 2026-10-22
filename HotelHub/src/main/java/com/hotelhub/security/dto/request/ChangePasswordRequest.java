package com.hotelhub.security.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ChangePasswordRequest {
    @NotBlank(message = "mật khẩu không được để trống")
    private String oldPassword; // Xác minh mật khẩu hiện tại

    @NotBlank(message = "Không được để trống")
    private String newPassword; //Mật khẩu muốn thay đổi

    @NotBlank(message = "không được để trống")
    private String confirmPassword; // Nhập lại mật khẩu mới để tránh gõ sai
}
