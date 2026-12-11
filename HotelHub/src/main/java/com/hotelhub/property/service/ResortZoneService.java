package com.hotelhub.property.service;

import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.property.domain.ResortZone;
import com.hotelhub.property.dto.response.ResortZoneResponse;
import com.hotelhub.property.exception.PropertyErrorCode;
import com.hotelhub.property.repository.ResortZoneRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ResortZoneService {

    private final ResortZoneRepository zones;

    public List<ResortZoneResponse> list() {
        return zones.findAllByDeletedFalseOrderByNameAsc().stream().map(ResortZoneResponse::new).toList();
    }

    @Transactional
    public ResortZoneResponse create(String name, ResortZone.Kind kind) {
        ResortZone zone = new ResortZone();
        zone.setKind(kind);
        return saveName(zone, name);
    }

    @Transactional
    public ResortZoneResponse rename(String id, String name) {
        return saveName(getZone(id), name);
    }

    public ResortZone getZone(String id) {
        return zones.findById(id)
                .filter(zone -> !zone.isDeleted())
                .orElseThrow(() -> new BusinessException(PropertyErrorCode.RESORT_ZONE_NOT_FOUND));
    }

    private ResortZoneResponse saveName(ResortZone zone, String name) {
        zone.setName(name.strip());
        try {
            return new ResortZoneResponse(zones.saveAndFlush(zone));
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(PropertyErrorCode.RESORT_ZONE_NAME_ALREADY_EXISTS);
        }
    }
}
