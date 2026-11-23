package com.hotelhub.guest.service;

import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.dto.response.BookingResponse;
import com.hotelhub.common.response.PageResponse;
import com.hotelhub.guest.domain.Guest;
import com.hotelhub.guest.domain.IdType;
import com.hotelhub.guest.dto.request.GuestBlacklistRequest;
import com.hotelhub.guest.dto.request.GuestCreateRequest;
import com.hotelhub.guest.dto.request.GuestSearchCriteria;
import com.hotelhub.guest.dto.request.GuestUpdateRequest;
import com.hotelhub.guest.dto.response.GuestResponse;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public interface GuestService {

    /**
     * Tạo mới hồ sơ khách hàng
     */
    GuestResponse createGuest(GuestCreateRequest request);

    /**
     * Cập nhật thông tin khách hàng
     */
    GuestResponse updateGuest(String id, GuestUpdateRequest request);

    /**
     * Lấy thông tin chi tiết khách hàng theo ID
     */
    GuestResponse getGuestById(String id);

    /**
     * Tra cứu nhanh theo loại và số giấy tờ (CCCD/Passport)
     */
    GuestResponse getGuestByIdNumber(IdType idType, String idNumber);

    /**
     * Tìm kiếm và phân trang khách hàng theo đa tiêu chí
     */
    PageResponse<GuestResponse> searchGuests(GuestSearchCriteria criteria, Pageable pageable);

    /**
     * Đưa khách hàng vào Blacklist (Danh sách đen)
     */
    GuestResponse blacklistGuest(String id, GuestBlacklistRequest request);

    /**
     * Gỡ khách hàng khỏi Blacklist (Phục hồi về ACTIVE)
     */
    GuestResponse unblacklistGuest(String id);

    /**
     * Xóa mềm hồ sơ khách hàng
     */
    void deleteGuest(String id);

    /**
     * Tích lũy số đêm/lượt lưu trú cho khách hàng và tự động nâng hạng VIP (được gọi khi Check-out)
     */
    void incrementTotalStays(String id);

    GuestResponse getGuestByPhone(String phoneNumber);

    List<BookingResponse> getBookingsByGuestId(String guestId);

    /**
     * Lấy hồ sơ Guest gắn với tài khoản User hiện tại (có thể trả null nếu chưa đặt phòng lần nào)
     */
    GuestResponse getGuestByUserId(String userId);

    /**
     * Tìm hoặc tạo/liên kết hồ sơ Guest cho tài khoản User đang đăng nhập
     */
    Guest resolveOrCreateGuestForUser(
            String userId,
            String fullName,
            String phoneNumber,
            String email,
            IdType idType,
            String idNumber
    );

}