package com.hotelhub.property.service;

import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingItem;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.common.config.JpaConfig;
import com.hotelhub.common.config.SecurityAuditorAware;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.housekeeping.domain.HousekeepingTask;
import com.hotelhub.housekeeping.enums.TaskType;
import com.hotelhub.property.domain.ResortZone;
import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.dto.request.RoomStatusUpdateRequest;
import com.hotelhub.property.dto.request.room.RoomRequest;
import com.hotelhub.property.mapper.PropertyMapperImpl;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.LocalDate;

import static com.hotelhub.property.domain.RoomStatus.*;
import static com.hotelhub.property.exception.PropertyErrorCode.*;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(showSql = false, properties = {
        "spring.datasource.url=jdbc:h2:mem:roomIntegrity;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa",
        "spring.datasource.password=", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect", "spring.sql.init.mode=never"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({RoomServiceImpl.class, PropertyMapperImpl.class, ResortZoneService.class,
        JpaConfig.class, SecurityAuditorAware.class})
class RoomIntegrityTest {
    @Autowired private RoomService service;
    @Autowired private EntityManager em;
    private String id;
    private String zone;
    private String type;

    @BeforeEach
    void setup() {
        ResortZone building = new ResortZone();
        building.setName("Main");
        building.setKind(ResortZone.Kind.BUILDING);
        em.persist(building);
        zone = building.getId();
        type = createType("Standard", true);
        id = service.createRoom(request("A101", type, null)).id();
        reload();
    }

    private String createType(String code, boolean active) {
        RoomType roomType = RoomType.builder().code(code).name(code).maxOccupancy(2)
                .basePrice(BigDecimal.TEN).active(active).build();
        em.persist(roomType);
        return roomType.getId();
    }

    private RoomRequest request(String number, String typeId, Boolean active) {
        return new RoomRequest(number, 1, typeId, null, null, active, null, null, zone);
    }

    private void reload() {
        em.flush();
        em.clear();
    }

    private void reserve(BookingStatus status) {
        Booking booking = Booking.builder().bookingCode("TEST").guestId("guest").status(status)
                .checkInDate(LocalDate.now()).checkOutDate(LocalDate.now().plusDays(2)).build();
        booking.addItem(BookingItem.builder().roomTypeId(type).roomId(id).build());
        em.persist(booking);
        reload();
    }

    @Test
    void numberIsCaseInsensitiveAndReleasedOnlyAfterSoftDelete() {
        assertTrue(service.getRoomById(id).active());
        assertEquals(id, service.getRoomByNumber("a101").id());
        service.updateRoom(id, request("A102", type, true));
        reload();
        assertEquals(id, service.getRoomByNumber("a102").id());
        assertEquals(1, service.searchRooms(VACANT_CLEAN, 1, type, zone, PageRequest.of(0, 10)).getItems().size());
        service.deleteRoom(id);
        reload();
        assertTrue(em.find(Room.class, id).isDeleted());
        assertFalse(em.find(Room.class, id).isActive());
        assertTrue(service.getFloorPlan(null, null, null).isEmpty());
        assertTrue(service.searchRooms(null, null, null, null, PageRequest.of(0, 10)).getItems().isEmpty());
        assertNotEquals(id, service.createRoom(request("a102", type, null)).id());
    }

    @Test
    void rejectDuplicateOnCreation() {
        assertEquals(ROOM_NUMBER_ALREADY_EXISTS, assertThrows(BusinessException.class,
                () -> service.createRoom(request("a101", type, true))).getErrorCode());
    }

    @Test
    void rejectDuplicateOnRename() {
        var second = service.createRoom(request("A102", type, true));
        assertEquals(ROOM_NUMBER_ALREADY_EXISTS, assertThrows(BusinessException.class,
                () -> service.updateRoom(second.id(), request("a101", type, null))).getErrorCode());
    }

    @ParameterizedTest
    @EnumSource(value = BookingStatus.class, names = {"PENDING", "CONFIRMED", "CHECKED_IN"})
    void blockDeleteWhenReserved(BookingStatus status) {
        reserve(status);
        assertEquals(CANNOT_DELETE_ACTIVE_ROOM, assertThrows(BusinessException.class,
                () -> service.deleteRoom(id)).getErrorCode());
    }

    @ParameterizedTest
    @EnumSource(value = BookingStatus.class, names = {"CANCELLED", "CHECKED_OUT", "NO_SHOW"})
    void historicalBookingsDoNotBlockSoftDelete(BookingStatus status) {
        reserve(status);
        service.deleteRoom(id);
        reload();
        assertTrue(em.find(Room.class, id).isDeleted());
    }

    @Test
    void blockTypeChangeWhenReserved() {
        reserve(BookingStatus.CONFIRMED);
        String suite = createType("Suite", true);
        assertEquals(ROOM_RESERVED, assertThrows(BusinessException.class,
                () -> service.updateRoom(id, request("A101", suite, true))).getErrorCode());
    }

    @Test
    void blockDisablingWhenReserved() {
        reserve(BookingStatus.PENDING);
        assertEquals(ROOM_RESERVED, assertThrows(BusinessException.class,
                () -> service.updateRoom(id, request("A101", type, false))).getErrorCode());
    }

    @Test
    void preserveMaintenanceReasonWhenOmitted() {
        service.updateRoomStatus(id, new RoomStatusUpdateRequest(MAINTENANCE, "Repair"));
        reload();
        service.updateRoom(id, request("A101", type, null));
        reload();
        assertEquals("Repair", service.getRoomById(id).note());
        assertEquals(MAINTENANCE_NOTE_REQUIRED, assertThrows(BusinessException.class,
                () -> service.updateRoom(id, new RoomRequest("A101", 1, type, " ", null))).getErrorCode());
    }

    @Test
    void omittedActiveFlagDoesNotReopenRoom() {
        service.updateRoom(id, request("A101", type, false));
        reload();
        service.updateRoom(id, request("A102", type, null));
        reload();
        assertFalse(service.getRoomById(id).active());
        assertTrue(service.getAvailableRoomsByRoomType(type).isEmpty());
    }

    @Test
    void rejectInactiveType() {
        String closed = createType("Closed", false);
        assertEquals(ROOM_TYPE_INACTIVE, assertThrows(BusinessException.class,
                () -> service.createRoom(request("A102", closed, true))).getErrorCode());
    }

    @Test
    void cannotDisableOccupiedRoom() {
        em.find(Room.class, id).setStatus(OCCUPIED);
        reload();
        assertEquals(CANNOT_DEACTIVATE_ROOM, assertThrows(BusinessException.class,
                () -> service.updateRoom(id, request("A101", type, false))).getErrorCode());
    }

    @Test
    void cannotDeleteOccupiedRoom() {
        em.find(Room.class, id).setStatus(OCCUPIED);
        reload();
        assertThrows(BusinessException.class, () -> service.deleteRoom(id));
    }

    @Test
    void cannotDeleteRoomWithUnfinishedWork() {
        em.persist(HousekeepingTask.builder().roomId(id).taskType(TaskType.DEEP_CLEAN).build());
        reload();
        assertThrows(BusinessException.class, () -> service.deleteRoom(id));
    }

    @Test
    void rejectManualOccupied() {
        assertEquals(CANNOT_MANUALLY_OCCUPY_ROOM, assertThrows(BusinessException.class,
                () -> service.updateRoomStatus(id, new RoomStatusUpdateRequest(OCCUPIED, null))).getErrorCode());
    }

    @Test
    void maintenanceRequiresReason() {
        assertEquals(MAINTENANCE_NOTE_REQUIRED, assertThrows(BusinessException.class,
                () -> service.updateRoomStatus(id, new RoomStatusUpdateRequest(MAINTENANCE, " "))).getErrorCode());
    }
}
