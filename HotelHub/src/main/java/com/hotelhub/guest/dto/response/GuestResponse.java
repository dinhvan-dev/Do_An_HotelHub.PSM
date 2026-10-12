package com.hotelhub.guest.dto.response;

import com.hotelhub.guest.domain.Gender;
import com.hotelhub.guest.domain.GuestStatus;
import com.hotelhub.guest.domain.IdType;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GuestResponse {

    private String guestId;
    private String id;
    private String fullName;
    private String phoneNumber;
    private String email;
    private Gender gender;
    private IdType idType;
    private String idNumber;
    private LocalDate idIssueDate;
    private LocalDate dateOfBirth;
    private String nationality;
    private String address;
    private GuestStatus status;
    private boolean vip;
    private String preferences;
    private String blacklistReason;
    private Integer totalStays;
    private Instant createdAt;
    private Instant updatedAt;
}