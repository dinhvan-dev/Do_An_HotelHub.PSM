package com.hotelhub.guest.dto.request;

import com.hotelhub.guest.domain.Gender;
import com.hotelhub.guest.domain.IdType;
import jakarta.validation.constraints.*;
import lombok.*;

import java.time.LocalDate;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GuestUpdateRequest {

    @NotBlank(message = "Full name is required")
    @Size(max = 100, message = "Full name must not exceed 100 characters")
    private String fullName;

    @NotBlank(message = "Phone number is required")
    @Pattern(regexp = "^[0-9+]{9,15}$", message = "Phone number must be between 9 and 15 digits")
    private String phoneNumber;

    @Email(message = "Invalid email format")
    @Size(max = 100, message = "Email must not exceed 100 characters")
    private String email;

    private Gender gender;

    @NotNull(message = "ID type is required")
    private IdType idType;

    @NotBlank(message = "ID number is required")
    @Pattern(regexp = "^[A-Za-z0-9]{6,20}$", message = "ID number must contain only letters and digits (6-20 characters)")
    private String idNumber;

    @Past(message = "ID issue date must be in the past")
    private LocalDate idIssueDate;

    @Past(message = "Date of birth must be in the past")
    private LocalDate dateOfBirth;

    @Size(max = 50, message = "Nationality must not exceed 50 characters")
    private String nationality;

    @Size(max = 255, message = "Address must not exceed 255 characters")
    private String address;

    private String preferences;
}