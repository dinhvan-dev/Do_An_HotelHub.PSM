package com.hotelhub.property.dto.response;

import com.hotelhub.property.domain.ResortZone;

public record ResortZoneResponse(String id, String name, ResortZone.Kind kind, boolean defaultZone) {
    public ResortZoneResponse(ResortZone zone) {
        this(zone.getId(), zone.getName(), zone.getKind(), ResortZone.MAIN_BUILDING_ID.equals(zone.getId()));
    }
}
