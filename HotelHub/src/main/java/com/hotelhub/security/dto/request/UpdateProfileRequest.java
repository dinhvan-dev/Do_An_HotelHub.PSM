package com.hotelhub.security.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class UpdateProfileRequest {

    @NotBlank(message = "sổ điện thoại không được để trống")
    private String phoneNumber;

    @NotBlank(message = "fullName không được  để trống")
    private String fullName;

}
