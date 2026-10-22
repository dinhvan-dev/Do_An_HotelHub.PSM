package com.hotelhub.guest.service;

import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.dto.response.BookingResponse;
import com.hotelhub.booking.mapper.BookingMapper;
import com.hotelhub.booking.repository.BookingRepository;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.common.response.PageResponse;
import com.hotelhub.guest.domain.Guest;
import com.hotelhub.guest.domain.GuestStatus;
import com.hotelhub.guest.domain.IdType;
import com.hotelhub.guest.dto.request.GuestBlacklistRequest;
import com.hotelhub.guest.dto.request.GuestCreateRequest;
import com.hotelhub.guest.dto.request.GuestSearchCriteria;
import com.hotelhub.guest.dto.request.GuestUpdateRequest;
import com.hotelhub.guest.dto.response.GuestResponse;
import com.hotelhub.guest.exception.GuestErrorCode;
import com.hotelhub.guest.mapper.GuestMapper;
import com.hotelhub.guest.repository.GuestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class GuestServiceImpl implements GuestService {

    private final GuestRepository guestRepository;
    private final GuestMapper guestMapper;
    private final BookingRepository bookingRepository;

    // Ngưỡng số đêm lưu trú để tự động nâng hạng VIP (VD: 10 lần ở)
    private static final int VIP_THRESHOLD_STAYS = 10;
    private final BookingMapper bookingMapper;

    // =========================================================================
    // 1. TẠO MỚI HỒ SƠ KHÁCH HÀNG
    // =========================================================================

    @Override
    @Transactional
    public GuestResponse createGuest(GuestCreateRequest request) {
        log.info("[GuestService] Tạo mới hồ sơ khách hàng: {}, Giấy tờ: {} - {}",
                request.getFullName(), request.getIdType(), request.getIdNumber());

        if (guestRepository.existsByIdTypeAndIdNumberAndDeletedFalse(request.getIdType(), request.getIdNumber().trim())) {
            log.warn("[GuestService] Giấy tờ {} số {} đã tồn tại!", request.getIdType(), request.getIdNumber());
            throw new BusinessException(GuestErrorCode.GUEST_ID_NUMBER_ALREADY_EXISTS);
        }

        Guest guest = guestMapper.toEntity(request);
        guest.setStatus(GuestStatus.ACTIVE);
        guest.setVip(false);
        guest.setTotalStays(0);

        try {
            Guest savedGuest = guestRepository.save(guest);
            log.info("[GuestService] Tạo thành công khách hàng ID: {}", savedGuest.getId());
            return guestMapper.toResponse(savedGuest);
        } catch (DataIntegrityViolationException ex) {
            // Chống Race Condition khi 2 request gửi đồng thời cùng số CCCD
            log.error("[GuestService] Xung đột dữ liệu khi tạo khách hàng: {}", ex.getMessage());
            throw new BusinessException(GuestErrorCode.GUEST_ID_NUMBER_ALREADY_EXISTS);
        }
    }

    // =========================================================================
    // 2. CẬP NHẬT HỒ SƠ KHÁCH HÀNG
    // =========================================================================

    @Override
    @Transactional
    public GuestResponse updateGuest(String id, GuestUpdateRequest request) {
        log.info("[GuestService] Cập nhật hồ sơ khách hàng ID: {}", id);

        Guest guest = findEntityById(id);

        // Khóa không cho sửa giấy tờ tùy thân nếu khách đang bị Blacklist (tránh gian lận đổi danh tính)
        boolean isIdChanged = guest.getIdType() != request.getIdType()
                || !guest.getIdNumber().equalsIgnoreCase(request.getIdNumber().trim());

        if (isIdChanged) {
            if (guest.getStatus() == GuestStatus.BLACKLISTED) {
                log.warn("[GuestService] Từ chối đổi số giấy tờ của khách hàng đang bị Blacklist! ID: {}", id);
                throw new BusinessException(GuestErrorCode.GUEST_IS_BLACKLISTED);
            }

            if (guestRepository.existsByIdTypeAndIdNumberAndIdNotAndDeletedFalse(
                    request.getIdType(), request.getIdNumber().trim(), id)) {
                log.warn("[GuestService] Giấy tờ {} số {} đã thuộc về khách khác!", request.getIdType(), request.getIdNumber());
                throw new BusinessException(GuestErrorCode.GUEST_ID_NUMBER_ALREADY_EXISTS);
            }
        }

        guestMapper.updateEntityFromRequest(request, guest);
        Guest updatedGuest = guestRepository.save(guest);

        log.info("[GuestService] Cập nhật thành công khách hàng ID: {}", updatedGuest.getId());
        return guestMapper.toResponse(updatedGuest);
    }

    // =========================================================================
    // 3. TRA CỨU KHÁCH HÀNG
    // =========================================================================

    @Override
    public GuestResponse getGuestById(String id) {
        return guestMapper.toResponse(findEntityById(id));
    }

    @Override
    public GuestResponse getGuestByIdNumber(IdType idType, String idNumber) {
        return guestRepository.findByIdTypeAndIdNumberAndDeletedFalse(idType, idNumber.trim())
                .map(guestMapper::toResponse)
                .orElseThrow(() -> new BusinessException(GuestErrorCode.GUEST_NOT_FOUND));
    }

    @Override
    public PageResponse<GuestResponse> searchGuests(GuestSearchCriteria criteria, Pageable pageable) {
        String keyword = null;
        GuestStatus status = null;
        Boolean vip = null;
        String nationality = null;

        if (criteria != null) {
            keyword = StringUtils.hasText(criteria.getKeyword()) ? criteria.getKeyword().trim() : null;
            status = criteria.getStatus();
            vip = criteria.getVip();
            nationality = StringUtils.hasText(criteria.getNationality()) ? criteria.getNationality().trim() : null;
        }

        Page<Guest> page = guestRepository.searchGuests(keyword, status, vip, nationality, pageable);
        return PageResponse.from(page.map(guestMapper::toResponse));
    }

    // =========================================================================
    // 4. QUẢN LÝ BLACKLIST
    // =========================================================================

    @Override
    @Transactional
    public GuestResponse blacklistGuest(String id, GuestBlacklistRequest request) {
        log.warn("[GuestService] Đưa khách hàng ID: {} vào Blacklist", id);

        Guest guest = findEntityById(id);
        guest.setStatus(GuestStatus.BLACKLISTED);
        guest.setBlacklistReason(request.getReason().trim());

        Guest savedGuest = guestRepository.save(guest);
        return guestMapper.toResponse(savedGuest);
    }

    @Override
    @Transactional
    public GuestResponse unblacklistGuest(String id) {
        log.info("[GuestService] Gỡ khách hàng ID: {} khỏi Blacklist", id);

        Guest guest = findEntityById(id);
        if (guest.getStatus() != GuestStatus.BLACKLISTED) {
            log.warn("[GuestService] Khách hàng ID: {} không nằm trong Blacklist!", id);
            return guestMapper.toResponse(guest);
        }

        guest.setStatus(GuestStatus.ACTIVE);
        guest.setBlacklistReason(null);

        Guest savedGuest = guestRepository.save(guest);
        return guestMapper.toResponse(savedGuest);
    }

    // =========================================================================
    // 5. TÍCH LŨY LƯU TRÚ & NÂNG HẠNG VIP (DÙNG CHO MODULE BOOKING SAU NÀY)
    // =========================================================================

    @Override
    @Transactional
    public void incrementTotalStays(String id) {
        Guest guest = findEntityById(id);
        int newTotal = (guest.getTotalStays() == null ? 0 : guest.getTotalStays()) + 1;
        guest.setTotalStays(newTotal);

        // Tự động nâng hạng VIP nếu vượt ngưỡng
        if (newTotal >= VIP_THRESHOLD_STAYS && !guest.isVip()) {
            guest.setVip(true);
            log.info("[GuestService] Khách hàng ID: {} đạt mốc {} lần lưu trú, tự động nâng hạng VIP!", id, newTotal);
        }

        guestRepository.save(guest);
    }

    @Override
    public GuestResponse getGuestByPhone(String phoneNumber) {
        if (phoneNumber == null || phoneNumber.isBlank())
        {
            throw new BusinessException(GuestErrorCode.GUEST_NOT_FOUND);
        }
        return guestRepository.findByPhoneNumberAndDeletedFalse(phoneNumber.trim())
                .map(guestMapper::toResponse)
                .orElseThrow(() -> new BusinessException(GuestErrorCode.GUEST_NOT_FOUND));
    }

    @Override
    public List<BookingResponse> getBookingsByGuestId(String guestId) {
        log.info("[GuestService] Lấy lịch sử đặt phòng cho khách hàng ID: {}", guestId);

        // 1. Kiểm tra xem khách hàng có tồn tại không và lấy thông tin khách
        Guest guest = findEntityById(guestId);

        // 2. Lấy danh sách booking của khách từ DB
        List<Booking> bookings = bookingRepository.findAllByGuestIdAndDeletedFalseOrderByCreatedAtDesc(guestId);

        // 3. Map sang List DTO
        List<BookingResponse> responses = bookingMapper.toResponseList(bookings);

        // 4. Gán trực tiếp Tên và SĐT của khách vào từng đơn đặt phòng (gọn gàng, không cần hàm phụ)
        responses.forEach(resp -> {
            resp.setGuestName(guest.getFullName());
            resp.setGuestPhone(guest.getPhoneNumber());
        });

        return responses;
    }


    // =========================================================================
    // 6. XÓA MỀM HỒ SƠ
    // =========================================================================

    @Override
    @Transactional
    public void deleteGuest(String id) {
        log.info("[GuestService] Yêu cầu xóa hồ sơ khách hàng ID: {}", id);

        Guest guest = findEntityById(id);
        // 1. Danh sách các trạng thái booking đang hoạt động hoặc sắp tới
        List<BookingStatus> activeStatuses = List.of(
                BookingStatus.PENDING,
                BookingStatus.CONFIRMED,
                BookingStatus.CHECKED_IN
        );

        // 2. Chặn xóa nếu khách đang có đơn phòng hoạt động (Kích hoạt mã lỗi 3005)
        if (bookingRepository.existsByGuestIdAndStatusInAndDeletedFalse(id, activeStatuses)) {
            log.warn("[GuestService] Từ chối xóa khách hàng ID: {} vì đang có đơn đặt phòng hoạt động!", id);
            throw new BusinessException(GuestErrorCode.CANNOT_DELETE_GUEST_WITH_ACTIVE_BOOKING);
        }
        guest.setDeleted(true);
        guestRepository.save(guest);

        log.info("[GuestService] Đã xóa mềm hồ sơ khách hàng ID: {}", id);
    }

    // =========================================================================
    // HELPER METHODS
    // =========================================================================

    private Guest findEntityById(String id) {
        return guestRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new BusinessException(GuestErrorCode.GUEST_NOT_FOUND));
    }
}