package com.hotelhub.guest.repository;

import com.hotelhub.guest.domain.Guest;
import com.hotelhub.guest.domain.GuestStatus;
import com.hotelhub.guest.domain.IdType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface GuestRepository extends JpaRepository<Guest, String> {

    @Query("SELECT g FROM Guest g WHERE g.guestId = :id AND g.deleted = false")
    Optional<Guest> findByIdAndDeletedFalse(@Param("id") String id);

    Optional<Guest> findByUserIdAndDeletedFalse(String userId);

    boolean existsByIdTypeAndIdNumberAndDeletedFalse(IdType idType, String idNumber);

    @Query("SELECT COUNT(g) > 0 FROM Guest g WHERE g.idType = :idType AND g.idNumber = :idNumber AND g.guestId <> :excludeId AND g.deleted = false")
    boolean existsByIdTypeAndIdNumberAndIdNotAndDeletedFalse(@Param("idType") IdType idType, @Param("idNumber") String idNumber, @Param("excludeId") String excludeId);

    Optional<Guest> findByIdTypeAndIdNumberAndDeletedFalse(IdType idType, String idNumber);

    List<Guest> findAllByPhoneNumberAndDeletedFalse(String phoneNumber);

    Optional<Guest> findByPhoneNumberAndDeletedFalse(String phoneNumber);

    /**
     * Tìm kiếm và phân trang khách hàng theo đa tiêu chí.
     * Cung cấp countQuery tường minh để tối ưu hóa hiệu năng phân trang trên PostgreSQL.
     */
    @Query(
            value = """
            SELECT g FROM Guest g
            WHERE g.deleted = false
              AND (:keyword IS NULL OR :keyword = '' 
                   OR LOWER(g.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR g.phoneNumber LIKE CONCAT('%', :keyword, '%')
                   OR LOWER(g.email) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(g.idNumber) LIKE LOWER(CONCAT('%', :keyword, '%')))
              AND (:status IS NULL OR g.status = :status)
              AND (:vip IS NULL OR g.vip = :vip)
              AND (:nationality IS NULL OR :nationality = '' OR LOWER(g.nationality) = LOWER(:nationality))
        """,
            countQuery = """
            SELECT COUNT(g) FROM Guest g
            WHERE g.deleted = false
              AND (:keyword IS NULL OR :keyword = '' 
                   OR LOWER(g.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR g.phoneNumber LIKE CONCAT('%', :keyword, '%')
                   OR LOWER(g.email) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(g.idNumber) LIKE LOWER(CONCAT('%', :keyword, '%')))
              AND (:status IS NULL OR g.status = :status)
              AND (:vip IS NULL OR g.vip = :vip)
              AND (:nationality IS NULL OR :nationality = '' OR LOWER(g.nationality) = LOWER(:nationality))
        """
    )
    Page<Guest> searchGuests(
            @Param("keyword") String keyword,
            @Param("status") GuestStatus status,
            @Param("vip") Boolean vip,
            @Param("nationality") String nationality,
            Pageable pageable
    );
}