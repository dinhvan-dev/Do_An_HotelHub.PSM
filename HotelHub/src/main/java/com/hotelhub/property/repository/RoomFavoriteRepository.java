package com.hotelhub.property.repository;

import com.hotelhub.property.domain.RoomFavorite;
import com.hotelhub.property.domain.RoomGuestKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;

public interface RoomFavoriteRepository extends JpaRepository<RoomFavorite, RoomGuestKey> {
    @Query("""
        select f.id.roomTypeId from RoomFavorite f, RoomType t
        where f.id.userId = :userId and f.id.roomTypeId = t.roomTypeId
        and t.active = true and t.deleted = false
        """)
    List<String> activeFavorites(String userId);
}
