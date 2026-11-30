package com.hotelhub.property.repository;

import com.hotelhub.property.domain.RoomCategory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RoomCategoryRepository extends JpaRepository<RoomCategory, String> {

    @Query("SELECT rc FROM RoomCategory rc WHERE rc.categoryId = :id AND rc.deleted = false")
    Optional<RoomCategory> findByIdAndDeletedFalse(@Param("id") String id);

    Optional<RoomCategory> findByCodeAndDeletedFalse(String code);

    boolean existsByCodeAndDeletedFalse(String code);

    @Query("SELECT COUNT(rc) > 0 FROM RoomCategory rc WHERE rc.code = :code AND rc.categoryId <> :id AND rc.deleted = false")
    boolean existsByCodeAndIdNotAndDeletedFalse(@Param("code") String code, @Param("id") String id);

    List<RoomCategory> findAllByActiveTrueAndDeletedFalseOrderByTierLevelAscNameAsc();

    Page<RoomCategory> findAllByDeletedFalse(Pageable pageable);

    long countByDeletedFalse();
}
