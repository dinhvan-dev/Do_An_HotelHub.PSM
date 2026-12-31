package com.hotelhub.housekeeping;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotelhub.billing.constant.BillingConstants;
import com.hotelhub.billing.domain.GuestWallet;
import com.hotelhub.billing.domain.Payment;
import com.hotelhub.billing.enums.ChargeType;
import com.hotelhub.billing.enums.PaymentMethod;
import com.hotelhub.billing.enums.PaymentStatus;
import com.hotelhub.billing.enums.PaymentType;
import com.hotelhub.billing.service.BillingService;
import com.hotelhub.billing.repository.BookingChargeRepository;
import com.hotelhub.billing.repository.PaymentRepository;
import com.hotelhub.billing.service.VnPayServiceImpl;
import com.hotelhub.billing.util.VnPayUtil;
import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingItem;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.scheduler.BookingExpirationWorker;
import com.hotelhub.notification.consumer.NotificationKafkaConsumer;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.hotelhub.guest.domain.Guest;
import com.hotelhub.guest.domain.IdType;
import com.hotelhub.housekeeping.domain.HousekeepingTask;
import com.hotelhub.housekeeping.enums.TaskStatus;
import com.hotelhub.housekeeping.enums.TaskType;
import com.hotelhub.housekeeping.repository.HousekeepingTaskRepository;
import com.hotelhub.property.domain.LodgingKind;
import com.hotelhub.property.domain.ResortZone;
import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.security.domain.CustomUserDetails;
import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.User;
import com.hotelhub.security.jwt.JwtTokenProvider;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "vnpay.tmn-code=TESTHV01",
        "vnpay.hash-secret=hotelhub-checkout-test",
        "vnpay.payment-url=https://example.test/pay",
        "vnpay.return-url=http://localhost:5173/payment/callback"
})
@AutoConfigureMockMvc
@Transactional
class HousekeepingCheckoutTest {
    @MockitoBean BookingExpirationWorker expirationWorker;
    @MockitoBean NotificationKafkaConsumer notificationConsumer;
    @MockitoBean KafkaTemplate<String, Object> kafka;
    private static final String HOUSEKEEPING = "/api/v1/housekeeping";
    private static final BigDecimal ROOM_TOTAL = BigDecimal.valueOf(200_000);

    @Autowired MockMvc mvc;
    @Autowired EntityManager entityManager;
    @Autowired JwtTokenProvider tokens;
    @Autowired HousekeepingTaskRepository tasks;
    @Autowired BookingChargeRepository charges;
    @Autowired PaymentRepository payments;
    @Autowired BillingService billing;
    @Autowired VnPayServiceImpl vnPay;
    @Autowired ObjectMapper json;

    @ParameterizedTest
    @EnumSource(BookingStatus.class)
    void cannotSettleOutsideCheckout(BookingStatus status) throws Exception {
        Booking booking = booking(room(RoomStatus.OCCUPIED));
        booking.setStatus(status);
        String reception = bearer(Role.RECEPTIONIST);
        for (String method : List.of("CASH", "WALLET")) {
            String payment = json.writeValueAsString(Map.of("bookingCode", booking.getBookingCode(),
                    "paymentMethod", method, "paymentType", "SETTLEMENT", "amount", ROOM_TOTAL));
            mvc.perform(post("/api/v1/billing/payments").header(AUTHORIZATION, reception)
                            .contentType(APPLICATION_JSON).content(payment))
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(5017));
        }
        String gateway = json.writeValueAsString(Map.of("bookingCode", booking.getBookingCode(),
                "paymentType", "SETTLEMENT"));
        mvc.perform(post("/api/v1/billing/vnpay/create-payment-url").header(AUTHORIZATION, reception)
                        .contentType(APPLICATION_JSON).content(gateway))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(5017));
        assertThat(payments.findByBookingIdAndDeletedFalse(booking.getId())).isEmpty();
        assertThat(booking.getStatus()).isEqualTo(status);
    }

    @ParameterizedTest
    @EnumSource(value = BookingStatus.class, names = {"PENDING", "CONFIRMED"})
    void checkoutRequiresCheckInEvenWhenARoomIsAssigned(BookingStatus status) throws Exception {
        Room room = room(RoomStatus.VACANT_CLEAN);
        Booking booking = booking(room);
        booking.setStatus(status);
        String payload = json.writeValueAsString(Map.of("minibarByRoom", Map.of(room.getId(), Map.of()),
                "settlement", Map.of("method", "CASH", "amount", ROOM_TOTAL)));
        mvc.perform(post("/api/v1/bookings/" + booking.getId() + "/check-out")
                        .header(AUTHORIZATION, bearer(Role.RECEPTIONIST)).contentType(APPLICATION_JSON).content(payload))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(3007));
        String gateway = json.writeValueAsString(Map.of("bookingCode", booking.getBookingCode(),
                "paymentType", "SETTLEMENT", "checkout", true));
        mvc.perform(post("/api/v1/billing/vnpay/create-payment-url").header(AUTHORIZATION, bearer(Role.MANAGER))
                        .contentType(APPLICATION_JSON).content(gateway))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(5017));
        assertThat(payments.findByBookingIdAndDeletedFalse(booking.getId())).isEmpty();
        assertThat(room.getStatus()).isEqualTo(RoomStatus.VACANT_CLEAN);
        assertThat(booking.getStatus()).isEqualTo(status);
    }

    @Test
    void oldStandaloneVnPayLinkCannotSettleBeforeCheckIn() {
        Booking booking = booking(room(RoomStatus.VACANT_CLEAN));
        booking.setStatus(BookingStatus.CONFIRMED);
        String reference = booking.getBookingCode() + "_12345";
        Payment pending = payments.save(Payment.builder().bookingId(booking.getId()).paymentCode(reference)
                .paymentMethod(PaymentMethod.VN_PAY).paymentType(PaymentType.SETTLEMENT)
                .paymentStatus(PaymentStatus.PENDING).amount(ROOM_TOTAL).build());
        VnPayServiceImpl callback = AopTestUtils.getTargetObject(vnPay);
        var result = callback.processVnPayReturn(vnpayCallback(reference, Long.toString(System.currentTimeMillis()), "00"));
        assertThat(result.isSuccess()).isFalse();
        assertThat(pending.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @ParameterizedTest
    @EnumSource(value = PaymentType.class, names = {"DEPOSIT", "FULL_PAYMENT"})
    void advancePaymentDoesNotSettleTheBill(PaymentType type) throws Exception {
        Booking booking = booking(room(RoomStatus.VACANT_CLEAN));
        booking.setStatus(BookingStatus.PENDING);
        String payload = json.writeValueAsString(Map.of("bookingCode", booking.getBookingCode(),
                "paymentMethod", "CASH", "paymentType", type,
                "amount", type == PaymentType.DEPOSIT ? 50000 : ROOM_TOTAL));
        mvc.perform(post("/api/v1/billing/payments").header(AUTHORIZATION, bearer(Role.RECEPTIONIST))
                        .contentType(APPLICATION_JSON).content(payload))
                .andExpect(status().isCreated());
        assertThat(billing.getBillSummary(booking.getBookingCode()).isSettled()).isFalse();
        assertThat(payments.findByBookingIdAndDeletedFalse(booking.getId())).singleElement()
                .extracting(Payment::getPaymentType).isEqualTo(type);
    }

    @Test
    void fullyPrepaidGuestStillChecksOutWithoutASecondCharge() throws Exception {
        Room room = room(RoomStatus.OCCUPIED);
        Booking booking = booking(room);
        minibarAlreadyChecked(booking, room);
        payments.save(Payment.builder().bookingId(booking.getId()).paymentMethod(PaymentMethod.CASH)
                .paymentType(PaymentType.FULL_PAYMENT).paymentStatus(PaymentStatus.COMPLETED).amount(ROOM_TOTAL).build());
        var prepaid = billing.getBillSummary(booking.getBookingCode());
        assertThat(prepaid.getBalance()).isZero();
        assertThat(prepaid.isSettled()).isFalse();
        mvc.perform(post("/api/v1/bookings/" + booking.getId() + "/check-out")
                        .header(AUTHORIZATION, bearer(Role.RECEPTIONIST)).contentType(APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CHECKED_OUT"));
        assertThat(billing.getBillSummary(booking.getBookingCode()).isSettled()).isTrue();
        assertThat(payments.findByBookingIdAndDeletedFalse(booking.getId())).singleElement()
                .extracting(Payment::getPaymentType).isEqualTo(PaymentType.FULL_PAYMENT);
    }

    @ParameterizedTest
    @EnumSource(value = PaymentMethod.class, names = {"CASH", "BANK_TRANSFER"})
    void checksEveryRoomBeforeSettlementThenCleansVacatedRooms(PaymentMethod method) throws Exception {
        Room first = room(RoomStatus.OCCUPIED);
        Room second = room(RoomStatus.OCCUPIED);
        Booking booking = booking(first, second);
        booking.setExpectedCheckInTime(LocalTime.of(16, 30));
        booking.setExpectedCheckOutTime(LocalTime.of(10, 15));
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

        if (method == PaymentMethod.BANK_TRANSFER) {
            mvc.perform(post(checkout).header(AUTHORIZATION, reception).contentType(APPLICATION_JSON)
                            .content("{\"settlement\":{\"method\":\"BANK_TRANSFER\",\"amount\":235000}}"))
                    .andExpect(status().isBadRequest());
            assertThat(payments.findByBookingIdAndDeletedFalse(booking.getId())).isEmpty();
        }
        String settlement = method == PaymentMethod.CASH
                ? "{\"settlement\":{\"method\":\"CASH\",\"amount\":235000}}"
                : "{\"settlement\":{\"method\":\"BANK_TRANSFER\",\"amount\":235000,\"transferConfirmed\":true}}";
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post(checkout).header(AUTHORIZATION, reception).contentType(APPLICATION_JSON).content(settlement))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CHECKED_OUT"));
        }
        mvc.perform(get("/api/v1/bookings/" + booking.getId()).header(AUTHORIZATION, reception))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.expectedCheckInTime").value("16:30"))
                .andExpect(jsonPath("$.data.expectedCheckOutTime").value("10:15"));
        assertThat(payments.findByBookingIdAndDeletedFalse(booking.getId())).singleElement()
                .satisfies(payment -> {
                    assertThat(payment.getAmount()).isEqualByComparingTo("235000");
                    assertThat(payment.getPaymentMethod()).isEqualTo(method);
                });
        for (Room room : new Room[]{first, second}) {
            assertThat(entityManager.find(Room.class, room.getId()).getStatus()).isEqualTo(RoomStatus.VACANT_DIRTY);
            var pending = tasks.findByRoomIdAndTaskStatusInAndDeletedFalse(room.getId(), List.of(TaskStatus.PENDING));
            assertThat(pending).hasSize(1);
            var task = pending.getFirst();
            assertThat(task.getTaskType()).isEqualTo(TaskType.CHECKOUT_CLEAN);
            assertThat(task.getAssignedStaffId()).isNull();
            mvc.perform(get(HOUSEKEEPING + "/tasks").header(AUTHORIZATION, attendant).param("status", "PENDING"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[?(@.taskId == '%s')].roomNumber", task.getId())
                            .value(contains(room.getRoomNumber())));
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
    void guestDeclarationSettlesMultipleRoomsImmediatelyAndOnlyOnce() throws Exception {
        Room first = room(RoomStatus.OCCUPIED);
        Room second = room(RoomStatus.OCCUPIED);
        Booking booking = booking(first, second);
        String reception = bearer(Role.RECEPTIONIST);
        String checkout = "/api/v1/bookings/" + booking.getId() + "/check-out";
        String payload = json.writeValueAsString(Map.of(
                "minibarByRoom", Map.of(first.getId(), Map.of("mb-water", 2, "mb-beer", 2), second.getId(), Map.of()),
                "settlement", Map.of("method", "CASH", "amount", 270000)));
        for (int i = 0; i < 2; i++) {
            mvc.perform(post(checkout).header(AUTHORIZATION, reception).contentType(APPLICATION_JSON).content(payload))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CHECKED_OUT"));
        }
        assertThat(charges.findByBookingIdAndChargeTypeAndDeletedFalse(booking.getId(), ChargeType.MINIBAR))
                .singleElement().satisfies(charge -> assertThat(charge.getAmount()).isEqualByComparingTo("70000"));
        assertThat(payments.findByBookingIdAndDeletedFalse(booking.getId())).singleElement()
                .satisfies(payment -> assertThat(payment.getAmount()).isEqualByComparingTo("270000"));
        for (Room room : List.of(first, second)) {
            assertThat(tasks.findByRoomIdAndTaskStatusInAndDeletedFalse(room.getId(), List.of(TaskStatus.PENDING)))
                    .singleElement().extracting(HousekeepingTask::getTaskType).isEqualTo(TaskType.CHECKOUT_CLEAN);
        }
    }

    @Test
    void guestDeclarationReplacesAnOutstandingCheckWithoutWaiting() throws Exception {
        Room room = room(RoomStatus.OCCUPIED);
        Booking booking = booking(room);
        String reception = bearer(Role.RECEPTIONIST);
        mvc.perform(post(HOUSEKEEPING + "/bookings/" + booking.getId() + "/minibar-checks").header(AUTHORIZATION, reception))
                .andExpect(status().isOk());
        String payload = json.writeValueAsString(Map.of("minibarByRoom", Map.of(room.getId(), Map.of()),
                "settlement", Map.of("method", "CASH", "amount", 200000)));
        mvc.perform(post("/api/v1/bookings/" + booking.getId() + "/check-out")
                        .header(AUTHORIZATION, reception).contentType(APPLICATION_JSON).content(payload))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CHECKED_OUT"));
        assertThat(charges.findByBookingIdAndChargeTypeAndDeletedFalse(booking.getId(), ChargeType.MINIBAR)).isEmpty();
    }

    @Test
    void guestDeclarationRejectsInvalidProductsAndOtherRooms() throws Exception {
        Room room = room(RoomStatus.OCCUPIED);
        Booking booking = booking(room);
        String reception = bearer(Role.RECEPTIONIST);
        for (var declaration : List.of(Map.of(room.getId(), Map.of("mb-beer", 3)),
                Map.of(room.getId(), Map.of("unknown", 1)), Map.of("other-room", Map.of()))) {
            String payload = json.writeValueAsString(Map.of("minibarByRoom", declaration,
                    "settlement", Map.of("method", "CASH", "amount", 200000)));
            mvc.perform(post("/api/v1/bookings/" + booking.getId() + "/check-out")
                            .header(AUTHORIZATION, reception).contentType(APPLICATION_JSON).content(payload))
                    .andExpect(status().is4xxClientError());
        }
        assertThat(payments.findByBookingIdAndDeletedFalse(booking.getId())).isEmpty();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CHECKED_IN);
    }

    @Test
    void transferSettlesOnlyTheRemainderAndDoesNotIncreaseCashInHand() throws Exception {
        Room room = room(RoomStatus.OCCUPIED);
        Booking booking = booking(room);
        booking.setTotalAmount(BigDecimal.valueOf(1_700_000));
        payments.save(Payment.builder().bookingId(booking.getId()).paymentType(PaymentType.DEPOSIT)
                .paymentMethod(PaymentMethod.CASH).paymentStatus(PaymentStatus.COMPLETED)
                .amount(BigDecimal.valueOf(510_000)).build());
        entityManager.flush();
        var before = billing.getShiftReport(null, null, null);
        String path = "/api/v1/bookings/" + booking.getId() + "/check-out";
        String reception = bearer(Role.RECEPTIONIST);
        String transfer = """
                {"minibarByRoom":{"%s":{"mb-beer":2}},
                 "settlement":{"method":"BANK_TRANSFER","amount":1260000,"transferConfirmed":true}}
                """.formatted(room.getId());
        mvc.perform(post(path).header(AUTHORIZATION, reception).contentType(APPLICATION_JSON).content(transfer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CHECKED_OUT"));
        assertThat(billing.getBillSummary(booking.getBookingCode()).getBalance()).isZero();
        var after = billing.getShiftReport(null, null, null);
        assertThat(after.getNetCashInHand()).isEqualByComparingTo(before.getNetCashInHand());
        assertThat(after.getTotalBankTransferCollected().subtract(before.getTotalBankTransferCollected()))
                .isEqualByComparingTo("1260000");
    }

    @Test
    void settlesWalletAndCreatesCleaningWorkInOneStep() throws Exception {
        Room room = room(RoomStatus.OCCUPIED);
        Booking booking = booking(room);
        minibarAlreadyChecked(booking, room);
        GuestWallet wallet = GuestWallet.builder().guestId(booking.getGuestId()).balance(BigDecimal.valueOf(250_000)).build();
        entityManager.persist(wallet);
        String url = "/api/v1/bookings/" + booking.getId() + "/check-out";
        mvc.perform(post(url).header(AUTHORIZATION, bearer(Role.RECEPTIONIST)).contentType(APPLICATION_JSON)
                        .content("{\"settlement\":{\"method\":\"WALLET\",\"amount\":200000}}"))
                .andExpect(status().isForbidden());
        assertThat(wallet.getBalance()).isEqualByComparingTo("250000");
        mvc.perform(post(url).header(AUTHORIZATION, bearer(Role.MANAGER)).contentType(APPLICATION_JSON)
                        .content("{\"settlement\":{\"method\":\"WALLET\",\"amount\":200000}}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CHECKED_OUT"));
        assertThat(wallet.getBalance()).isEqualByComparingTo("50000");
        assertThat(room.getStatus()).isEqualTo(RoomStatus.VACANT_DIRTY);
        assertThat(tasks.findByRoomIdAndTaskStatusInAndDeletedFalse(room.getId(), List.of(TaskStatus.PENDING))).hasSize(1);
    }

    @Test
    void vnpayCheckoutWaitsForConfirmationAndCanBeReplayed() throws Exception {
        Room room = room(RoomStatus.OCCUPIED);
        Booking booking = booking(room);
        booking.setTotalAmount(BigDecimal.valueOf(165_000));
        String request = json.writeValueAsString(Map.of("bookingCode", booking.getBookingCode(),
                "paymentType", "SETTLEMENT", "checkout", true,
                "minibarByRoom", Map.of(room.getId(), Map.of("mb-beer", 1))));
        String path = "/api/v1/billing/vnpay/create-payment-url";
        mvc.perform(post(path).header(AUTHORIZATION, bearer(Role.ACCOUNTANT)).contentType(APPLICATION_JSON).content(request))
                .andExpect(status().isForbidden());
        String reception = bearer(Role.RECEPTIONIST);
        mvc.perform(post(path).header(AUTHORIZATION, reception).contentType(APPLICATION_JSON).content(request))
                .andExpect(status().isForbidden());
        assertThat(payments.findByBookingIdAndDeletedFalse(booking.getId())).isEmpty();
        var urlResponse = mvc.perform(post(path).header(AUTHORIZATION, bearer(Role.MANAGER)).contentType(APPLICATION_JSON).content(request))
                .andExpect(status().isOk()).andReturn().getResponse();
        String url = json.readTree(urlResponse.getContentAsByteArray()).path("data").path("paymentUrl").asText();
        String reference = UriComponentsBuilder.fromUriString(url).build().getQueryParams().getFirst("vnp_TxnRef");
        assertThat(reference).endsWith(BillingConstants.VNPAY_CHECKOUT_REFERENCE_SUFFIX);
        assertThat(charges.findByBookingIdAndChargeTypeAndDeletedFalse(booking.getId(), ChargeType.MINIBAR))
                .singleElement().satisfies(charge -> assertThat(charge.getAmount()).isEqualByComparingTo("35000"));
        assertThat(room.getStatus()).isEqualTo(RoomStatus.OCCUPIED);
        mvc.perform(post("/api/v1/bookings/" + booking.getId() + "/check-out").header(AUTHORIZATION, reception)
                        .contentType(APPLICATION_JSON).content("{\"settlement\":{\"method\":\"CASH\",\"amount\":200000}}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(5016));

        // The fixture and the simulated callback share the rollback-only test transaction.
        VnPayServiceImpl callback = AopTestUtils.getTargetObject(vnPay);
        String transactionNo = Long.toString(System.currentTimeMillis());
        assertThat(callback.processVnPayReturn(vnpayCallback(reference, transactionNo, "02")).isSuccess()).isFalse();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CHECKED_IN);
        Map<String, String> confirmed = vnpayCallback(reference, transactionNo, "00");
        assertThat(callback.processVnPayIpn(confirmed).getRspCode()).isEqualTo("00");
        assertThat(callback.processVnPayReturn(confirmed).getMessage()).contains("Đã tất toán và trả phòng");
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CHECKED_OUT);
        assertThat(room.getStatus()).isEqualTo(RoomStatus.VACANT_DIRTY);
        assertThat(payments.findByBookingIdAndDeletedFalse(booking.getId())).singleElement()
                .extracting(Payment::getPaymentStatus).isEqualTo(PaymentStatus.COMPLETED);
        assertThat(tasks.findByRoomIdAndTaskStatusInAndDeletedFalse(room.getId(), List.of(TaskStatus.PENDING))).hasSize(1);
    }

    private Map<String, String> vnpayCallback(String reference, String transactionNo, String status) {
        Map<String, String> params = new HashMap<>(Map.of(
                "vnp_TmnCode", "TESTHV01",
                "vnp_TxnRef", reference,
                "vnp_TransactionNo", transactionNo,
                "vnp_Amount", "20000000",
                "vnp_ResponseCode", "00",
                "vnp_TransactionStatus", status,
                "vnp_BankCode", "NCB"));
        String signed = VnPayUtil.buildPaymentUrl("https://example.test/return", params, "hotelhub-checkout-test");
        params.put("vnp_SecureHash", UriComponentsBuilder.fromUriString(signed).build().getQueryParams().getFirst("vnp_SecureHash"));
        return params;
    }

    private void minibarAlreadyChecked(Booking booking, Room room) {
        tasks.save(HousekeepingTask.builder().roomId(room.getId()).bookingId(booking.getId())
                .taskType(TaskType.MINIBAR_CHECK).taskStatus(TaskStatus.COMPLETED).minibarItems(Map.of())
                .minibarPostedAt(Instant.now()).build());
    }

    @Test
    void canReassignStayoverWithoutChangingOccupiedRoom() throws Exception {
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
    }

    @Test
    void rejectsTaskForMissingRoom() {
        HousekeepingTask orphan = HousekeepingTask.builder()
                .roomId(UUID.randomUUID().toString()).taskType(TaskType.CHECKOUT_CLEAN).build();
        assertThatThrownBy(() -> tasks.saveAndFlush(orphan))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_housekeeping_tasks_room");
    }

    @Test
    void archivedRoomKeepsCancelledTaskAccessible() throws Exception {
        String reception = bearer(Role.RECEPTIONIST);
        Room archived = room(RoomStatus.VACANT_DIRTY);
        HousekeepingTask history = tasks.saveAndFlush(HousekeepingTask.builder()
                .roomId(archived.getId()).taskType(TaskType.CHECKOUT_CLEAN)
                .taskStatus(TaskStatus.CANCELLED).build());
        archived.setDeleted(true);
        archived.setActive(false);
        entityManager.flush();
        String path = HOUSEKEEPING + "/tasks/" + history.getId();
        mvc.perform(get(path).header(AUTHORIZATION, reception))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.roomNumber").isEmpty());
        mvc.perform(patch(path + "/cancel").header(AUTHORIZATION, reception))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.taskStatus").value("CANCELLED"));
    }

    @Test
    void onlyHousekeepingStaffCanClaimAndCompleteCleaningWork() throws Exception {
        Room room = room(RoomStatus.VACANT_DIRTY);
        HousekeepingTask task = tasks.save(HousekeepingTask.builder()
                .roomId(room.getId()).taskType(TaskType.CHECKOUT_CLEAN).build());
        String path = HOUSEKEEPING + "/tasks/" + task.getId();
        String admin = bearer(Role.ADMIN);
        String manager = bearer(Role.MANAGER);
        String attendant = bearer(Role.HOUSEKEEPER);

        for (String supervisor : List.of(admin, manager)) {
            mvc.perform(get(path).header(AUTHORIZATION, supervisor)).andExpect(status().isOk());
            mvc.perform(patch(path + "/start").header(AUTHORIZATION, supervisor))
                    .andExpect(status().isForbidden());
        }

        mvc.perform(patch(path + "/start").header(AUTHORIZATION, attendant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.assignedStaffId").isNotEmpty());

        for (String supervisor : List.of(admin, manager)) {
            mvc.perform(patch(path + "/complete").header(AUTHORIZATION, supervisor))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(patch(path + "/complete").header(AUTHORIZATION, attendant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.taskStatus").value("COMPLETED"));
    }

    private Room room(RoomStatus status) {
        return room(status, entityManager.getReference(ResortZone.class, ResortZone.MAIN_BUILDING_ID), 10, LodgingKind.ROOM);
    }

    @Test
    void staffCanListZonesAndFilterCleaningTasksForAStandaloneZone() throws Exception {
        ResortZone villaZone = new ResortZone();
        villaZone.setName("Khu thử " + UUID.randomUUID());
        villaZone.setKind(ResortZone.Kind.STANDALONE);
        entityManager.persist(villaZone);

        Room main = room(RoomStatus.VACANT_DIRTY);
        Room villa = room(RoomStatus.VACANT_DIRTY, villaZone, null, LodgingKind.VILLA);
        String reception = bearer(Role.RECEPTIONIST);
        String housekeeping = bearer(Role.HOUSEKEEPER);
        for (Room target : List.of(main, villa)) {
            mvc.perform(post(HOUSEKEEPING + "/tasks").header(AUTHORIZATION, reception).contentType(APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("roomId", target.getId(), "taskType", "CHECKOUT_CLEAN"))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.zoneId").value(target.getResortZone().getId()));
        }

        for (String staff : List.of(reception, housekeeping)) {
            mvc.perform(get("/api/v1/resort-zones").header(AUTHORIZATION, staff))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[?(@.id == '%s')].name", villaZone.getId()).value(contains(villaZone.getName())));
        }
        mvc.perform(post("/api/v1/resort-zones").header(AUTHORIZATION, reception).contentType(APPLICATION_JSON)
                        .content("{\"name\":\"Restricted zone\",\"kind\":\"STANDALONE\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(get(HOUSEKEEPING + "/tasks").header(AUTHORIZATION, housekeeping)
                        .param("status", "PENDING").param("zoneId", villaZone.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].roomId").value(villa.getId()))
                .andExpect(jsonPath("$.data[0].zoneName").value(villaZone.getName()))
                .andExpect(jsonPath("$.data[0].lodgingKind").value("VILLA"))
                .andExpect(jsonPath("$.data[0].floor").isEmpty());
    }

    private Room room(RoomStatus status, ResortZone zone, Integer floor, LodgingKind kind) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        RoomType type = RoomType.builder().name("HK Test").code("HK-" + suffix)
                .basePrice(ROOM_TOTAL).maxOccupancy(2).lodgingKind(kind).build();
        entityManager.persist(type);
        Room room = Room.builder().roomType(type).roomNumber(suffix).floor(floor).status(status)
                .resortZone(zone).build();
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
