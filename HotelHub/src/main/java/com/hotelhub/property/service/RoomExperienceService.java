package com.hotelhub.property.service;

import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.common.exception.CommonErrorCode;
import com.hotelhub.property.domain.*;
import com.hotelhub.property.exception.PropertyErrorCode;
import com.hotelhub.property.repository.*;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RoomExperienceService {
    private final RoomReviewRepository reviews;
    private final RoomFavoriteRepository favorites;
    private final RoomTypeRepository rooms;

    public record ReviewInput(@NotNull @Min(1) @Max(5) Integer rating,
                              @NotBlank @Size(max = 1000) String feedback) {}
    public record Review(String roomTypeId, int rating, String feedback, Instant reviewedAt) {
        static Review of(RoomReview r) {
            return new Review(r.getId().roomTypeId(), r.getRating(), r.getFeedback(), r.getReviewedAt());
        }
    }
    public record ReviewPage(List<Review> items, boolean hasMore) {}
    public record MyRooms(List<String> favorites, List<RoomReviewRepository.Stay> stays, List<Review> reviews) {}

    public List<RoomReviewRepository.Summary> ratings() {
        return reviews.summaries();
    }

    public ReviewPage list(String roomTypeId, int page) {
        requireActive(roomTypeId);
        if (page < 0 || page > Integer.MAX_VALUE / 6) throw new BusinessException(CommonErrorCode.INVALID_REQUEST);
        var slice = reviews.findByIdRoomTypeIdOrderByReviewedAtDescIdUserIdAsc(roomTypeId, PageRequest.of(page, 6));
        return new ReviewPage(slice.stream().map(Review::of).toList(), slice.hasNext());
    }

    public MyRooms mine(String userId) {
        return new MyRooms(favorites.activeFavorites(userId), reviews.completedStays(userId, null),
                reviews.findByIdUserId(userId).stream().map(Review::of).toList());
    }

    @Transactional
    public void favorite(String userId, String roomTypeId, boolean save) {
        var key = new RoomGuestKey(userId, roomTypeId);
        if (save) {
            requireActive(roomTypeId);
            favorites.save(new RoomFavorite(key));
        } else {
            favorites.deleteById(key);
        }
    }

    @Transactional
    public void review(String userId, String roomTypeId, ReviewInput input) {
        if (reviews.completedStays(userId, roomTypeId).isEmpty()) {
            throw new BusinessException(CommonErrorCode.UNAUTHORIZED, "Bạn chỉ có thể đánh giá loại phòng đã trả.");
        }
        reviews.save(new RoomReview(new RoomGuestKey(userId, roomTypeId),
                input.rating(), input.feedback().strip(), Instant.now()));
    }

    @Transactional
    public void removeReview(String userId, String roomTypeId) {
        reviews.deleteById(new RoomGuestKey(userId, roomTypeId));
    }

    private void requireActive(String roomTypeId) {
        rooms.findByIdAndDeletedFalse(roomTypeId).filter(RoomType::isActive)
                .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_TYPE_NOT_FOUND));
    }
}
