package com.hotelhub.property.repository;

import com.hotelhub.property.domain.RoomGuestKey;
import com.hotelhub.property.domain.RoomReview;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;

public interface RoomReviewRepository extends JpaRepository<RoomReview, RoomGuestKey> {
    interface Summary {
        String getRoomTypeId();
        Double getAverageRating();
        Long getReviewCount();
    }

    interface Stay {
        String getBookingId();
        String getRoomTypeId();
        String getRoomTypeName();
    }

    @Query("""
        select r.id.roomTypeId as roomTypeId, avg(r.rating) as averageRating, count(r) as reviewCount
        from RoomReview r, RoomType t where r.id.roomTypeId = t.roomTypeId
        and t.active = true and t.deleted = false group by r.id.roomTypeId
        """)
    List<Summary> summaries();

    Slice<RoomReview> findByIdRoomTypeIdOrderByReviewedAtDescIdUserIdAsc(String roomTypeId, Pageable pageable);
    List<RoomReview> findByIdUserId(String userId);

    @Query("""
        select distinct b.bookingId as bookingId, i.roomTypeId as roomTypeId, t.name as roomTypeName
        from BookingItem i join i.booking b, Guest g, RoomType t
        where g.userId = :userId and g.guestId = b.guestId and g.deleted = false
        and b.status = com.hotelhub.booking.domain.BookingStatus.CHECKED_OUT
        and b.deleted = false and i.deleted = false and t.roomTypeId = i.roomTypeId
        and t.active = true and t.deleted = false
        and (:roomTypeId is null or i.roomTypeId = :roomTypeId)
        """)
    List<Stay> completedStays(String userId, String roomTypeId);
}
