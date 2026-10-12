package com.hotelhub.guest.mapper;

import com.hotelhub.guest.domain.Guest;
import com.hotelhub.guest.dto.request.GuestCreateRequest;
import com.hotelhub.guest.dto.request.GuestUpdateRequest;
import com.hotelhub.guest.dto.response.GuestResponse;
import org.mapstruct.*;

import java.util.List;

@Mapper(
        componentModel = "spring",
        unmappedTargetPolicy = ReportingPolicy.IGNORE,
        nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE // Không ghi đè null lên dữ liệu cũ khi update
)
public interface GuestMapper {

    @Mapping(target = "guestId", ignore = true)
    Guest toEntity(GuestCreateRequest request);

    @Mapping(target = "guestId", ignore = true)
    void updateEntityFromRequest(GuestUpdateRequest request, @MappingTarget Guest guest);

    @Mapping(target = "guestId", source = "guestId")
    @Mapping(target = "id", source = "guestId")
    GuestResponse toResponse(Guest guest);

    List<GuestResponse> toResponseList(List<Guest> guests);

    /**
     * Tự động chuẩn hóa (trim) khoảng trắng cho các trường chuỗi quan trọng
     */
    @AfterMapping
    default void trimStrings(@MappingTarget Guest guest) {
        if (guest.getFullName() != null) {
            guest.setFullName(guest.getFullName().trim());
        }
        if (guest.getPhoneNumber() != null) {
            guest.setPhoneNumber(guest.getPhoneNumber().trim());
        }
        if (guest.getEmail() != null) {
            guest.setEmail(guest.getEmail().trim().toLowerCase());
        }
        if (guest.getIdNumber() != null) {
            guest.setIdNumber(guest.getIdNumber().trim());
        }
    }
}