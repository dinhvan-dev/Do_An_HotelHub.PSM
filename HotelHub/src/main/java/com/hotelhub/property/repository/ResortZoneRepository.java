package com.hotelhub.property.repository;

import com.hotelhub.property.domain.ResortZone;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ResortZoneRepository extends JpaRepository<ResortZone, String> {
    List<ResortZone> findAllByDeletedFalseOrderByNameAsc();
}
