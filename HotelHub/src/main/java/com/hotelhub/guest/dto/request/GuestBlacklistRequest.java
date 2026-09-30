package com.hotelhub.guest.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GuestBlacklistRequest {

    @NotBlank(message = "Blacklist reason is mandatory")
    @Size(max = 500, message = "Blacklist reason must not exceed 500 characters")
    private String reason;
}