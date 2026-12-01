package com.hotelhub.property.domain;

/**
 * Hướng nhìn (View) chuẩn của Loại phòng (mặc định) và Phòng vật lý (ghi đè theo vị trí tầng/mặt đứng).
 */
public enum RoomViewType {
    OCEAN("Hướng biển"),
    CITY("Hướng phố"),
    GARDEN("Hướng vườn"),
    POOL("Hướng hồ bơi"),
    MOUNTAIN("Hướng núi"),
    COURTYARD("Hướng sân trong");

    private final String displayName;

    RoomViewType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
