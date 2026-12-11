package com.hotelhub.booking.service;

import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingItem;
import com.hotelhub.booking.domain.FloorPreference;
import com.hotelhub.property.domain.ResortZone;
import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.domain.RoomViewType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RoomAutoAssignerTest {

    private final RoomAutoAssigner assigner = new RoomAutoAssigner();

    private Room room(String id, String number, Integer floor, String note) {
        return Room.builder()
                .roomId(id)
                .roomNumber(number)
                .floor(floor)
                .status(RoomStatus.VACANT_CLEAN)
                .note(note)
                .active(true)
                .build();
    }

    private BookingItem item(String id, String roomTypeId) {
        return BookingItem.builder()
                .bookingItemId(id)
                .roomTypeId(roomTypeId)
                .adults(2)
                .children(0)
                .build();
    }

    private ResortZone zone(String id, String name) {
        ResortZone zone = new ResortZone();
        zone.setId(id);
        zone.setName(name);
        return zone;
    }

    @Test
    void prioritizesOneZoneAndFallsBackToAnotherWhenBothUnitsCannotFit() {
        ResortZone west = zone("west", "Khu vườn");
        ResortZone east = zone("east", "Khu biển");
        Room quietEast = room("east-v01", "V-01", null, "Yên tĩnh");
        Room westOne = room("west-b01", "B-01", null, "Gần sảnh");
        Room westTwo = room("west-b02", "B-02", null, null);
        quietEast.setResortZone(east);
        westOne.setResortZone(west);
        westTwo.setResortZone(west);
        Booking booking = Booking.builder().preferQuietRoom(true)
                .items(List.of(item("first", "garden-standard"), item("second", "garden-family")))
                .build();

        var combined = assigner.suggestAssignments(booking, Map.of(
                "garden-standard", List.of(quietEast, westOne), "garden-family", List.of(westTwo)));
        assertEquals(Map.of("first", westOne, "second", westTwo), combined.assignedByItemId());
        assertTrue(combined.reasonsByItemId().get("first").stream().anyMatch(reason -> reason.contains("Khu vườn")));

        var split = assigner.suggestAssignments(booking, Map.of(
                "garden-standard", List.of(quietEast), "garden-family", List.of(westTwo)));
        assertEquals(Map.of("first", quietEast, "second", westTwo), split.assignedByItemId());
    }

    @Test
    void placesTheRemainingUnitInTheZoneOfTheGuestSelectedUnit() {
        ResortZone west = zone("west", "Khu vườn");
        Room reserved = room("reserved", "B-01", null, null);
        reserved.setResortZone(west);
        Room remainingWest = room("west-other", "B-02", null, "Gần sảnh");
        remainingWest.setResortZone(zone("west", "Khu vườn"));
        Room quietEast = room("east-other", "V-02", null, "Yên tĩnh");
        quietEast.setResortZone(zone("east", "Khu biển"));
        BookingItem fixed = item("fixed", "villa-type");
        fixed.setRoomId(reserved.getId());
        Booking booking = Booking.builder().preferQuietRoom(true)
                .items(List.of(fixed, item("remaining", "villa-type"))).build();

        var result = assigner.suggestAssignments(booking, Map.of(
                "villa-type", List.of(reserved, quietEast, remainingWest)), Map.of(reserved.getId(), reserved));

        assertEquals(Map.of("remaining", remainingWest), result.assignedByItemId());
        assertTrue(result.reasonsByItemId().get("remaining").stream().anyMatch(reason -> reason.contains("Khu vườn")));
    }

    @Test
    void assignsStandaloneUnitsWithoutFloorToMultiRoomBookings() {
        Booking booking = Booking.builder()
                .floorPreference(FloorPreference.HIGH)
                .preferAdjacentRooms(true)
                .items(List.of(item("item-1", "rt-villa"), item("item-2", "rt-villa")))
                .build();

        List<Room> candidates = List.of(
                room("villa-1", "V-01", null, null),
                room("villa-2", "V-02", null, null)
        );
        var result = assigner.suggestAssignments(booking, Map.of("rt-villa", candidates));

        assertEquals(2, result.assignedByItemId().size());
        assertTrue(result.reasonsByItemId().values().stream().flatMap(List::stream)
                .noneMatch(reason -> reason.contains("Tầng")));
    }

    @Test
    void highFloorPreferenceSelectsHighestAvailableFloor() {
        Booking booking = Booking.builder()
                .bookingId("bk-1")
                .floorPreference(FloorPreference.HIGH)
                .items(List.of(item("item-1", "rt-dlx")))
                .build();

        List<Room> candidates = List.of(
                room("r-201", "201", 2, null),
                room("r-502", "502", 5, null),
                room("r-301", "301", 3, null)
        );

        var result = assigner.suggestAssignments(booking, Map.of("rt-dlx", candidates));
        assertEquals("502", result.assignedByItemId().get("item-1").getRoomNumber());
        assertTrue(result.reasonsByItemId().get("item-1").stream().anyMatch(r -> r.contains("Tầng 5")));
    }

    @Test
    void quietRoomPreferenceAvoidsElevatorAndFavorsQuietRooms() {
        Booking booking = Booking.builder()
                .bookingId("bk-2")
                .floorPreference(FloorPreference.ANY)
                .preferQuietRoom(true)
                .items(List.of(item("item-1", "rt-std")))
                .build();

        List<Room> candidates = List.of(
                room("r-301", "301", 3, "Gần thang máy"),
                room("r-305", "305", 3, "Phòng yên tĩnh, xa thang máy")
        );

        var result = assigner.suggestAssignments(booking, Map.of("rt-std", candidates));
        assertEquals("305", result.assignedByItemId().get("item-1").getRoomNumber());
        assertTrue(result.reasonsByItemId().get("item-1").contains("Phù hợp yêu cầu phòng yên tĩnh"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Hướng vườn", "Phòng góc cuối hành lang", "Không yên tĩnh", "Yên tĩnh nhưng gần thang máy"})
    void quietRoomPreferenceExplainsWhenQuietnessIsUnconfirmed(String note) {
        Booking booking = Booking.builder()
                .preferQuietRoom(true)
                .items(List.of(item("item-1", "rt-std")))
                .build();

        Room candidate = room("r-301", "301", 3, note);
        var result = assigner.suggestAssignments(booking, Map.of("rt-std", List.of(candidate)));

        assertEquals(candidate, result.assignedByItemId().get("item-1"));
        assertEquals(List.of("Trống sạch & không trùng lịch", "Chưa xác nhận độ yên tĩnh"),
                result.reasonsByItemId().get("item-1"));
    }

    @Test
    void adjacentRoomsPreferenceClustersMultiRoomBookingOnSameFloor() {
        Booking booking = Booking.builder()
                .bookingId("bk-3")
                .floorPreference(FloorPreference.HIGH)
                .preferAdjacentRooms(true)
                .items(List.of(item("item-1", "rt-dlx"), item("item-2", "rt-dlx")))
                .build();

        // Tầng 5 chỉ có 1 phòng lẻ; Tầng 3 có 2 phòng sát cạnh nhau 302 và 303
        List<Room> candidates = List.of(
                room("r-501", "501", 5, null),
                room("r-302", "302", 3, null),
                room("r-303", "303", 3, null),
                room("r-201", "201", 2, null)
        );

        var result = assigner.suggestAssignments(booking, Map.of("rt-dlx", candidates));
        Room assigned1 = result.assignedByItemId().get("item-1");
        Room assigned2 = result.assignedByItemId().get("item-2");

        assertNotNull(assigned1);
        assertNotNull(assigned2);
        assertEquals(3, assigned1.getFloor());
        assertEquals(3, assigned2.getFloor());
        assertNotEquals(assigned1.getId(), assigned2.getId());
        assertEquals(1, Math.abs(assigner.extractRoomOrdinal(assigned1) - assigner.extractRoomOrdinal(assigned2)));
    }

    @Test
    void viewPreferencePrioritizesMatchingRoomViewAndInheritsRoomTypeView() {
        RoomType deluxeType = RoomType.builder()
                .roomTypeId("rt-dlx")
                .viewType(RoomViewType.CITY)
                .build();

        Room roomCityHigh = Room.builder()
                .roomId("r-502")
                .roomNumber("502")
                .floor(5)
                .roomType(deluxeType) // kế thừa CITY từ RoomType
                .status(RoomStatus.VACANT_CLEAN)
                .active(true)
                .build();

        Room roomOceanFloor4 = Room.builder()
                .roomId("r-401")
                .roomNumber("401")
                .floor(4)
                .roomType(deluxeType)
                .viewType(RoomViewType.OCEAN) // ghi đè riêng OCEAN
                .status(RoomStatus.VACANT_CLEAN)
                .active(true)
                .build();

        Booking booking = Booking.builder()
                .bookingId("bk-view")
                .floorPreference(FloorPreference.HIGH)
                .viewPreference(RoomViewType.OCEAN)
                .items(List.of(item("item-1", "rt-dlx")))
                .build();

        var result = assigner.suggestAssignments(booking, Map.of("rt-dlx", List.of(roomCityHigh, roomOceanFloor4)));
        assertEquals("401", result.assignedByItemId().get("item-1").getRoomNumber());
        assertTrue(result.reasonsByItemId().get("item-1").contains("Khớp ưu tiên Hướng biển"));
    }
}
