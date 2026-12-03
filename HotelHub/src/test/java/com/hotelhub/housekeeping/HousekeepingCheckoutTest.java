package com.hotelhub.housekeeping;

import com.hotelhub.billing.domain.Payment;
import com.hotelhub.billing.enums.ChargeType;
import com.hotelhub.billing.enums.PaymentMethod;
import com.hotelhub.billing.enums.PaymentStatus;
import com.hotelhub.billing.enums.PaymentType;
import com.hotelhub.billing.repository.BookingChargeRepository;
import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingItem;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.guest.domain.Guest;
import com.hotelhub.guest.domain.IdType;
import com.hotelhub.housekeeping.domain.HousekeepingTask;
import com.hotelhub.housekeeping.enums.TaskStatus;
import com.hotelhub.housekeeping.enums.TaskType;
import com.hotelhub.housekeeping.repository.HousekeepingTaskRepository;
import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.security.domain.CustomUserDetails;
import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.User;
import com.hotelhub.security.jwt.JwtTokenProvider;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class HousekeepingCheckoutTest {
    private static final String HOUSEKEEPING = "/api/v1/housekeeping";
    private static final BigDecimal ROOM_TOTAL = BigDecimal.valueOf(200_000);

    @Autowired MockMvc mvc;
    @Autowired EntityManager entityManager;
    @Autowired JwtTokenProvider tokens;
    @Autowired HousekeepingTaskRepository tasks;
    @Autowired BookingChargeRepository charges;

    @Test
    void checksEveryRoomBeforeSettlementThenCleansVacatedRooms() throws Exception {
        Room first = room(RoomStatus.OCCUPIED);
        Room second = room(RoomStatus.OCCUPIED);
        Booking booking = booking(first, second);
        String reception = bearer(Role.RECEPTIONIST);
        String attendant = bearer(Role.HOUSEKEEPER);
        String colleague = bearer(Role.HOUSEKEEPER);
        String checkout = "/api/v1/bookings/" + booking.getId() + "/check-out";
        String checks = HOUSEKEEPING + "/bookings/" + booking.getId() + "/minibar-checks";
        mvc.perform(post(checkout).header(AUTHORIZATION, reception).contentType(APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(6012));

        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post(checks).header(AUTHORIZATION, reception))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(2));
        }
        var inspections = tasks.findByBookingIdAndTaskTypeAndDeletedFalseOrderByCreatedAtAsc(
                booking.getId(), TaskType.MINIBAR_CHECK);
        for (int i = 0; i < inspections.size(); i++) {
            HousekeepingTask task = inspections.get(i);
            String path = HOUSEKEEPING + "/tasks/" + task.getId();
            mvc.perform(patch(path + "/start").header(AUTHORIZATION, attendant))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.assignedStaffId").isNotEmpty());
            mvc.perform(patch(path + "/complete").header(AUTHORIZATION, colleague)
                            .contentType(APPLICATION_JSON).content("{\"minibarItems\":{}}"))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(6011));
            String minibar = i == 0 ? "{\"minibarItems\":{\"mb-beer\":1,\"mb-water\":1}}" : "{\"minibarItems\":{}}";
            mvc.perform(patch(path + "/complete").header(AUTHORIZATION, attendant)
                            .contentType(APPLICATION_JSON).content(minibar))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.taskStatus").value("COMPLETED"));
            entityManager.flush();
            entityManager.clear();
            for (int attempt = 0; attempt < 2; attempt++) {
                mvc.perform(patch(path + "/post-minibar").header(AUTHORIZATION, reception))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.minibarPostedAt").isNotEmpty());
            }
            assertThat(entityManager.find(Room.class, task.getRoomId()).getStatus()).isEqualTo(RoomStatus.OCCUPIED);
            if (i == 0) {
                mvc.perform(post(checkout).header(AUTHORIZATION, reception).contentType(APPLICATION_JSON).content("{}"))
                        .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(6012));
            }
        }
        assertThat(charges.findByBookingIdAndChargeTypeAndDeletedFalse(booking.getId(), ChargeType.MINIBAR))
                .singleElement().satisfies(charge -> assertThat(charge.getAmount()).isEqualByComparingTo("35000"));
        mvc.perform(post(checkout).header(AUTHORIZATION, reception).contentType(APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(3010));

        entityManager.persist(Payment.builder().bookingId(booking.getId())
                .amount(ROOM_TOTAL.add(BigDecimal.valueOf(35_000))).paymentMethod(PaymentMethod.CASH)
                .paymentType(PaymentType.SETTLEMENT).paymentStatus(PaymentStatus.COMPLETED).build());
        mvc.perform(post(checkout).header(AUTHORIZATION, reception).contentType(APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CHECKED_OUT"));
        for (Room room : new Room[]{first, second}) {
            assertThat(entityManager.find(Room.class, room.getId()).getStatus()).isEqualTo(RoomStatus.VACANT_DIRTY);
            var task = tasks.findByRoomIdAndTaskStatusInAndDeletedFalse(room.getId(),
                    List.of(TaskStatus.PENDING)).getFirst();
            assertThat(task.getTaskType()).isEqualTo(TaskType.CHECKOUT_CLEAN);
            String path = HOUSEKEEPING + "/tasks/" + task.getId();
            mvc.perform(patch(path + "/start").header(AUTHORIZATION, attendant))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.roomId").value(room.getId()))
                    .andExpect(jsonPath("$.data.roomNumber").value(room.getRoomNumber()))
                    .andExpect(jsonPath("$.data.floor").value(room.getFloor()));
            entityManager.flush();
            entityManager.clear();
            assertThat(entityManager.find(Room.class, room.getId()).getStatus()).isEqualTo(RoomStatus.CLEANING);
            mvc.perform(patch(path + "/complete").header(AUTHORIZATION, attendant)).andExpect(status().isOk());
            assertThat(entityManager.find(Room.class, room.getId()).getStatus()).isEqualTo(RoomStatus.VACANT_CLEAN);
        }
    }

    @Test
    void canReassignStayoverAndCancelAnOrphanWithoutChangingOccupiedRoom() throws Exception {
        Room occupied = room(RoomStatus.OCCUPIED);
        String reception = bearer(Role.RECEPTIONIST);
        CustomUserDetails employee = employee(Role.HOUSEKEEPER);
        String assigned = "Bearer " + tokens.generateAccessToken(employee);
        mvc.perform(post(HOUSEKEEPING + "/tasks").header(AUTHORIZATION, reception).contentType(APPLICATION_JSON)
                        .content("{\"roomId\":\"" + occupied.getId() + "\",\"taskType\":\"STAYOVER_CLEAN\"}"))
                .andExpect(status().isCreated());
        HousekeepingTask stayover = tasks.findByRoomIdAndTaskStatusInAndDeletedFalse(occupied.getId(),
                List.of(TaskStatus.PENDING)).getFirst();
        String path = HOUSEKEEPING + "/tasks/" + stayover.getId();
        mvc.perform(patch(path + "/assign").header(AUTHORIZATION, reception).contentType(APPLICATION_JSON)
                        .content("{\"assignedStaffId\":\"" + employee.getId() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.assignedStaffId").value(employee.getId()));
        mvc.perform(get(HOUSEKEEPING + "/tasks").header(AUTHORIZATION, assigned)
                        .param("floor", occupied.getFloor().toString()).param("status", "PENDING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.taskId == '%s')].roomNumber", stayover.getId())
                        .value(contains(occupied.getRoomNumber())))
                .andExpect(jsonPath("$.data[?(@.taskId == '%s')].assignedStaffName", stayover.getId())
                        .value(contains(employee.getFullName())));
        mvc.perform(patch(path + "/start").header(AUTHORIZATION, assigned)).andExpect(status().isOk());
        mvc.perform(patch(path + "/complete").header(AUTHORIZATION, assigned)).andExpect(status().isOk());
        assertThat(occupied.getStatus()).isEqualTo(RoomStatus.OCCUPIED);

        HousekeepingTask orphan = tasks.save(HousekeepingTask.builder()
                .roomId(UUID.randomUUID().toString()).taskType(TaskType.CHECKOUT_CLEAN).build());
        String orphanPath = HOUSEKEEPING + "/tasks/" + orphan.getId();
        mvc.perform(get(orphanPath).header(AUTHORIZATION, reception))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.roomNumber").isEmpty());
        mvc.perform(patch(orphanPath + "/cancel").header(AUTHORIZATION, reception))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.taskStatus").value("CANCELLED"));
    }

    private Room room(RoomStatus status) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        RoomType type = RoomType.builder().name("HK Test").code("HK-" + suffix)
                .basePrice(ROOM_TOTAL).maxOccupancy(2).build();
        entityManager.persist(type);
        Room room = Room.builder().roomType(type).roomNumber(suffix).floor(10).status(status).build();
        entityManager.persist(room);
        return room;
    }

    private Booking booking(Room... rooms) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Guest guest = Guest.builder().fullName("Housekeeping test").phoneNumber("0900000000")
                .idType(IdType.PASSPORT).idNumber(suffix).build();
        entityManager.persist(guest);
        Booking booking = Booking.builder().bookingCode("BK-HK-" + suffix).guestId(guest.getId())
                .checkInDate(LocalDate.now().minusDays(1)).checkOutDate(LocalDate.now())
                .status(BookingStatus.CHECKED_IN).totalAmount(ROOM_TOTAL).build();
        for (Room room : rooms) {
            booking.addItem(BookingItem.builder().roomId(room.getId()).roomTypeId(room.getRoomType().getId()).build());
        }
        entityManager.persist(booking);
        return booking;
    }

    private String bearer(Role role) {
        return "Bearer " + tokens.generateAccessToken(employee(role));
    }

    private CustomUserDetails employee(Role role) {
        String username = "hk-test-" + UUID.randomUUID();
        User user = User.builder().username(username).password("unused-test-password")
                .email(username + "@example.test").fullName("Housekeeping test").roles(Set.of(role)).build();
        entityManager.persist(user);
        return CustomUserDetails.build(user);
    }
}
