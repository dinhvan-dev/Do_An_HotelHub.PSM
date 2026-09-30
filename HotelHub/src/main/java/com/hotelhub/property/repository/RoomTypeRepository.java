package com.hotelhub.property.repository;

import com.hotelhub.property.domain.RoomType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface RoomTypeRepository extends JpaRepository<RoomType, UUID>,
        JpaSpecificationExecutor<RoomType> {

    /**
     * Tìm theo Code cơ bản (phục vụ kiểm tra nội bộ)
     */
    Optional<RoomType> findByCodeAndDeletedFalse(String code);

    Optional<RoomType> findByIdAndDeletedFalse(UUID id);

    /**
     * Lấy chi tiết Loại phòng kèm luôn Tiện ích (Eager fetch amenities)
     * Tránh lỗi LazyInitializationException khi hiển thị chi tiết ra giao diện
     */
    @EntityGraph(attributePaths = {"amenities"})
    @Query("SELECT rt FROM RoomType rt WHERE rt.code = :code AND rt.deleted = false")
    Optional<RoomType> findByCodeWithAmenities(@Param("code") String code);

    boolean existsByCodeAndDeletedFalse(String code);

    boolean existsByCodeAndIdNotAndDeletedFalse(String code, UUID id);

    /**
     * Lấy danh sách đang kinh doanh cho trang chủ (chỉ lấy loại phòng active và chưa xóa)
     */
    List<RoomType> findAllByActiveTrueAndDeletedFalse();

    /**
     * TÌM KIẾM THEO NGHIỆP VỤ ĐẶT PHÒNG:
     * Lọc loại phòng phù hợp với số lượng người lớn, trẻ em và khoảng giá
     */
    @Query("SELECT rt FROM RoomType rt " +
            "WHERE rt.active = true AND rt.deleted = false " +
            "AND (rt.maxOccupancy + rt.extraAdultsAllowed >= :adults) " +
            "AND (rt.extraChildrenAllowed >= :children) " +
            "AND (:minPrice IS NULL OR rt.basePrice >= :minPrice) " +
            "AND (:maxPrice IS NULL OR rt.basePrice <= :maxPrice)")
    List<RoomType> findAvailableRoomTypes(
            @Param("adults") int adults,
            @Param("children") int children,
            @Param("minPrice") BigDecimal minPrice,
            @Param("maxPrice") BigDecimal maxPrice
    );

    @EntityGraph(attributePaths = {"amenities"})
    @Query("SELECT rt FROM RoomType rt WHERE rt.id = :id AND rt.deleted = false")
    Optional<RoomType> findByIdWithAmenities(@Param("id") UUID id);

    /**
     * Phân trang quản trị Admin
     */
    Page<RoomType> findAllByDeletedFalse(Pageable pageable);
}