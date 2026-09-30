package com.hotelhub.guest.dto.request;

import com.hotelhub.guest.domain.GuestStatus;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GuestSearchCriteria {

    // Tìm kiếm mờ (LIKE %keyword%) theo Tên, SĐT, Email hoặc CCCD/Hộ chiếu
    private String keyword;

    // Lọc theo trạng thái: ACTIVE, BLACKLISTED, INACTIVE
    private GuestStatus status;

    // Lọc khách VIP
    private Boolean vip;

    // Lọc theo quốc tịch (VD: Vietnamese, Korean, American...)
    private String nationality;
}