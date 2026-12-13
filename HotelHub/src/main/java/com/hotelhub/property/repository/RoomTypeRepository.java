package com.hotelhub.property.repository;

import com.hotelhub.property.domain.RoomType;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface RoomTypeRepository extends JpaRepository<RoomType, String>,
        JpaSpecificationExecutor<RoomType> {

    /**
     * Tìm theo Code cơ bản (phục vụ kiểm tra nội bộ)
     */
    Optional<RoomType> findByCodeAndDeletedFalse(String code);

    @EntityGraph(attributePaths = {"roomCategory"})
    @Query("SELECT rt FROM RoomType rt WHERE rt.roomTypeId = :id AND rt.deleted = false")
    Optional<RoomType> findByIdAndDeletedFalse(@Param("id") String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT rt FROM RoomType rt WHERE rt.roomTypeId = :id AND rt.deleted = false")
    Optional<RoomType> findForBookingById(@Param("id") String id);

    /**
     * Lấy chi tiết Loại phòng kèm luôn Tiện ích (Eager fetch amenities)
     * Tránh lỗi LazyInitializationException khi hiển thị chi tiết ra giao diện
     */
    @EntityGraph(attributePaths = {"amenities", "roomCategory"})
    @Query("SELECT rt FROM RoomType rt WHERE rt.code = :code AND rt.deleted = false")
    Optional<RoomType> findByCodeWithAmenities(@Param("code") String code);

    boolean existsByCodeAndDeletedFalse(String code);

    @Query("SELECT COUNT(rt) > 0 FROM RoomType rt WHERE rt.code = :code AND rt.roomTypeId <> :id AND rt.deleted = false")
    boolean existsByCodeAndIdNotAndDeletedFalse(@Param("code") String code, @Param("id") String id);

    @Query("SELECT COUNT(rt) FROM RoomType rt WHERE rt.roomCategory.categoryId = :categoryId AND rt.deleted = false")
    long countByRoomCategoryIdAndDeletedFalse(@Param("categoryId") String categoryId);

    @Query("SELECT rt.roomCategory.categoryId, COUNT(rt) FROM RoomType rt WHERE rt.deleted = false AND rt.roomCategory IS NOT NULL GROUP BY rt.roomCategory.categoryId")
    List<Object[]> countRoomTypesGroupedByCategory();

    @EntityGraph(attributePaths = {"roomCategory"})
    @Query("SELECT rt FROM RoomType rt WHERE rt.roomTypeId IN :ids AND rt.deleted = false")
    List<RoomType> findAllByRoomTypeIdInAndDeletedFalse(@Param("ids") Collection<String> ids);

    /**
     * Lấy danh sách đang kinh doanh cho trang chủ (chỉ lấy loại phòng active, chưa xóa và hạng phòng cha cũng phải đang active)
     * Sắp xếp ổn định theo Bậc hạng phòng -> Giá cơ bản -> Tên loại phòng
     */
    @EntityGraph(attributePaths = {"roomCategory", "amenities"})
    @Query("SELECT rt FROM RoomType rt LEFT JOIN rt.roomCategory rc " +
            "WHERE rt.active = true AND rt.deleted = false " +
            "AND (rc IS NULL OR (rc.active = true AND rc.deleted = false)) " +
            "ORDER BY COALESCE(rc.tierLevel, 999) ASC, rt.basePrice ASC, rt.name ASC")
    List<RoomType> findAllByActiveTrueAndDeletedFalse();

    @EntityGraph(attributePaths = {"roomCategory", "amenities"})
    @Query("SELECT rt FROM RoomType rt LEFT JOIN rt.roomCategory rc " +
            "WHERE rt.active = true AND rt.deleted = false " +
            "AND (rc IS NULL OR (rc.active = true AND rc.deleted = false)) " +
            "AND (:roomCategoryId IS NULL OR rc.categoryId = :roomCategoryId) " +
            "ORDER BY COALESCE(rc.tierLevel, 999) ASC, rt.basePrice ASC, rt.name ASC")
    List<RoomType> findActiveByCategory(@Param("roomCategoryId") String roomCategoryId);

    /**
     * TÌM KIẾM THEO NGHIỆP VỤ ĐẶT PHÒNG:
     * Lọc loại phòng phù hợp với hạng phòng, số lượng người lớn, trẻ em và khoảng giá
     */
    @EntityGraph(attributePaths = {"roomCategory", "amenities"})
    @Query("SELECT rt FROM RoomType rt LEFT JOIN rt.roomCategory rc " +
            "WHERE rt.active = true AND rt.deleted = false " +
            "AND (rc IS NULL OR (rc.active = true AND rc.deleted = false)) " +
            "AND (:roomCategoryId IS NULL OR rc.categoryId = :roomCategoryId) " +
            "AND (rt.maxOccupancy + rt.extraAdultsAllowed >= :adults) " +
            "AND (rt.extraChildrenAllowed >= :children) " +
            "AND (:minPrice IS NULL OR rt.basePrice >= :minPrice) " +
            "AND (:maxPrice IS NULL OR rt.basePrice <= :maxPrice) " +
            "ORDER BY COALESCE(rc.tierLevel, 999) ASC, rt.basePrice ASC, rt.name ASC")
    List<RoomType> findAvailableRoomTypes(
            @Param("roomCategoryId") String roomCategoryId,
            @Param("adults") int adults,
            @Param("children") int children,
            @Param("minPrice") BigDecimal minPrice,
            @Param("maxPrice") BigDecimal maxPrice
    );

    @EntityGraph(attributePaths = {"amenities", "roomCategory"})
    @Query("SELECT rt FROM RoomType rt WHERE rt.roomTypeId = :id AND rt.deleted = false")
    Optional<RoomType> findByIdWithAmenities(@Param("id") String id);

    /**
     * Lấy toàn bộ danh sách loại phòng chưa xóa
     */
    @EntityGraph(attributePaths = {"roomCategory"})
    List<RoomType> findAllByDeletedFalse();

    /**
     * Phân trang quản trị Admin
     */
    @EntityGraph(attributePaths = {"roomCategory"})
    Page<RoomType> findAllByDeletedFalse(Pageable pageable);

    long countByDeletedFalse();
}
