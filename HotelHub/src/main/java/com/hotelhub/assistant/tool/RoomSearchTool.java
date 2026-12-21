package com.hotelhub.assistant.tool;

import com.hotelhub.assistant.domain.RoomSearchMemory;
import com.hotelhub.assistant.dto.request.RoomSearchRequest;
import com.hotelhub.assistant.dto.response.RoomRecommendationResponse;
import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.booking.dto.response.RoomAvailabilityResponse;
import com.hotelhub.booking.service.BookingService;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.property.domain.RoomType;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Component
public class RoomSearchTool {
    private final BookingService bookingService;
    private final RoomDetailTool catalog;

    public RoomSearchTool(BookingService bookingService, RoomDetailTool catalog) {
        this.bookingService = bookingService;
        this.catalog = catalog;
    }
    public void validate(RoomSearchRequest r) {
        if (r==null || r.getCheckInDate()==null || r.getCheckOutDate()==null || r.getAdults()==null || r.getChildren()==null
                || r.getCheckInDate().isBefore(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")))
                || !r.getCheckOutDate().isAfter(r.getCheckInDate())
                || ChronoUnit.DAYS.between(r.getCheckInDate(),r.getCheckOutDate())>RoomSearchMemory.MAX_STAY_NIGHTS
                || r.getAdults()<1 || r.getAdults()>10 || r.getChildren()<0 || r.getChildren()>6
                || r.getCheckOutDate().getYear()>9999
                || (r.getMaxPricePerNight()!=null && r.getMaxPricePerNight().signum()<0))
            throw new BusinessException(AssistantErrorCode.INVALID_SEARCH);
    }
    // Chỉ đề xuất một phòng cho toàn bộ nhóm; chưa tự chia nhiều phòng.
    public List<RoomRecommendationResponse> search(RoomSearchRequest r) {
        return matches(r).stream().limit(8).toList();
    }
    public Optional<RoomRecommendationResponse> findExact(RoomSearchRequest r, String roomTypeId) {
        String id = RoomDetailTool.requireId(roomTypeId);
        return matches(r).stream().filter(x -> x.getRoomTypeId().equals(id)).findFirst();
    }
    private List<RoomRecommendationResponse> matches(RoomSearchRequest r) {
        validate(r);
        String categoryId = catalog.activeCategoryId(r.getRoomCategoryId());
        return bookingService.checkAvailability(r.getCheckInDate(),r.getCheckOutDate(),categoryId).stream()
                .filter(x -> !RoomDetailTool.isSample(x.getRoomTypeCode()))
                .filter(x -> x.getAvailableRoomsCount()!=null && x.getAvailableRoomsCount()>0)
                .filter(x -> x.getMaxOccupancy()!=null
                        && r.getAdults()+r.getChildren()<=RoomType.totalGuestCapacity(
                                x.getMaxOccupancy(), x.getExtraAdultsAllowed(), x.getExtraChildrenAllowed()))
                .filter(x -> x.getBasePrice()!=null && (r.getMaxPricePerNight()==null || x.getBasePrice().compareTo(r.getMaxPricePerNight())<=0))
                // Chỉ dùng hướng nhìn của loại phòng; không cam kết hướng nhìn của phòng vật lý.
                .filter(x -> r.getViewType()==null || r.getViewType()==x.getViewType())
                .filter(x -> r.getBed() == null || r.getBed().matches(x.getBedConfiguration()))
                .sorted(Comparator.comparing(RoomAvailabilityResponse::getBasePrice)
                        .thenComparing(RoomAvailabilityResponse::getRoomTypeId))
                .map(x -> new RoomRecommendationResponse(x.getRoomTypeId(),x.getRoomTypeName(),x.getRoomCategoryName(),
                        x.getViewType()==null?null:x.getViewType().name(),x.getBasePrice(),x.getMaxOccupancy(),
                        x.getExtraAdultsAllowed(),x.getExtraChildrenAllowed(),x.getAvailableRoomsCount(),x.getCoverImageUrl(),
                        x.getAmenities()==null? Set.of():Set.copyOf(x.getAmenities()),r.getCheckInDate(),r.getCheckOutDate(),r.getAdults(),r.getChildren(), x.getBedConfiguration(), x.getSizeM2()))
                .toList();
    }
}
