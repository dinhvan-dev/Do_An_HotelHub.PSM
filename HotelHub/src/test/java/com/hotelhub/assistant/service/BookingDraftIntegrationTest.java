package com.hotelhub.assistant.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotelhub.assistant.dto.request.BookingDraftConfirmRequest;
import com.hotelhub.assistant.dto.request.BookingDraftRequest;
import com.hotelhub.assistant.dto.response.BookingDraftResponse;
import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.assistant.tool.ToolExecutor;
import com.hotelhub.billing.domain.GuestWallet;
import com.hotelhub.billing.enums.PaymentMethod;
import com.hotelhub.billing.exception.BillingErrorCode;
import com.hotelhub.billing.repository.BookingChargeRepository;
import com.hotelhub.billing.repository.GuestWalletRepository;
import com.hotelhub.billing.repository.PaymentRepository;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.dto.request.BookingItemRequest;
import com.hotelhub.booking.dto.request.GuestBookingCreateRequest;
import com.hotelhub.booking.exception.BookingErrorCode;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.common.exception.CommonErrorCode;
import com.hotelhub.common.exception.ErrorCode;
import com.hotelhub.guest.domain.IdType;
import com.hotelhub.guest.domain.Guest;
import com.hotelhub.guest.repository.GuestRepository;
import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.repository.ResortZoneRepository;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import com.hotelhub.security.domain.CustomUserDetails;
import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.User;
import com.hotelhub.security.jwt.JwtTokenProvider;
import com.hotelhub.security.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "vnpay.tmn-code=TEST0001",
        "vnpay.hash-secret=synthetic-phase-seven-only",
        "vnpay.payment-url=https://sandbox.vnpaytest.vn/paymentv2/vpcpay.html"
})
@AutoConfigureMockMvc
class BookingDraftIntegrationTest {
    @Autowired BookingDraftService drafts;
    @Autowired ToolExecutor tools;
    @Autowired RoomTypeRepository roomTypes;
    @Autowired RoomRepository rooms;
    @Autowired ResortZoneRepository zones;
    @Autowired BookingChargeRepository charges;
    @Autowired PaymentRepository payments;
    @Autowired GuestWalletRepository wallets;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired ChatMemoryService chatMemory;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired GuestRepository guests;
    @Autowired JwtTokenProvider tokens;
    @MockitoBean KafkaTemplate<String, Object> kafka;

    private final List<String> owners = new ArrayList<>();
    private final List<String> webUsers = new ArrayList<>();
    private RoomType roomType;
    private String roomId;
    private final LocalDate checkIn = ChatMemoryService.today().plusDays(12);
    private final LocalDate checkOut = checkIn.plusDays(2);
    private static final BigDecimal NIGHTLY_RATE = new BigDecimal("1570123");

    @BeforeEach
    void createIsolatedInventory() {
        String suffix = UUID.randomUUID().toString().substring(0, 12);
        roomType = roomTypes.saveAndFlush(RoomType.builder().code("DRAFT-IT-" + suffix).name("Draft integration " + suffix)
                .basePrice(NIGHTLY_RATE).maxOccupancy(3).build());
        var zone = zones.findById("00000000-0000-4000-8000-000000000001").orElseThrow();
        roomId = rooms.saveAndFlush(Room.builder().roomNumber("IT-" + suffix).roomType(roomType)
                .resortZone(zone).floor(1).build()).getId();
    }

    @AfterEach
    void removeOnlyIsolatedTestData() {
        for (String owner : owners) {
            chatMemory.list(owner, 0).forEach(c -> chatMemory.delete(owner, c.getId()));
            jdbc.update("DELETE FROM assistant_booking_drafts WHERE owner_id = ?", owner);
            jdbc.update("DELETE FROM wallet_transactions WHERE user_id = ?", owner);
            jdbc.update("DELETE FROM guest_wallets WHERE user_id = ?", owner);
            var guestIds = jdbc.queryForList("SELECT id FROM guests WHERE user_id = ?", String.class, owner);
            for (String guestId : guestIds) {
                for (String bookingId : jdbc.queryForList("SELECT id FROM bookings WHERE guest_id = ?", String.class, guestId)) {
                    jdbc.update("DELETE FROM payments WHERE booking_id = ?", bookingId);
                    jdbc.update("DELETE FROM booking_charges WHERE booking_id = ?", bookingId);
                    jdbc.update("DELETE FROM booking_items WHERE booking_id = ?", bookingId);
                    jdbc.update("DELETE FROM bookings WHERE id = ?", bookingId);
                }
                jdbc.update("DELETE FROM guests WHERE id = ?", guestId);
            }
        }
        users.deleteAllById(webUsers);
        if (roomId != null) rooms.deleteById(roomId);
        if (roomType != null) roomTypes.deleteById(roomType.getId());
    }

    @Test
    void guestCanFollowNaturalSearchThroughClarificationToDraftWithoutBooking() throws Exception {
        var customer = webUser(Role.GUEST);
        String token = bearer(customer);
        String chat = "/api/v1/assistant/chat";
        String draftsUrl = "/api/v1/assistant/booking-drafts";
        var format = java.time.format.DateTimeFormatter.ofPattern("dd/MM/uuuu");
        String text = "Còn phòng nào cho 2 người lớn từ %s đến %s, giá dưới 3 triệu mỗi đêm?"
                .formatted(format.format(checkIn), format.format(checkOut));
        var first = mvc.perform(post(chat).header(AUTHORIZATION, token).contentType(APPLICATION_JSON)
                        .content(json.writeValueAsBytes(java.util.Map.of("message", text))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.missingFields[0]").value("CHILDREN"))
                .andReturn().getResponse();
        var conversation = json.readTree(first.getContentAsByteArray()).at("/data/conversationId").asText();
        var next = mvc.perform(post(chat).header(AUTHORIZATION, token).contentType(APPLICATION_JSON)
                        .content(json.writeValueAsBytes(java.util.Map.of("conversationId", conversation, "message", "Không có trẻ em"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.actions[0].type").value("PREPARE_BOOKING_DRAFT"))
                .andReturn().getResponse();
        var data = json.readTree(next.getContentAsByteArray()).get("data");
        for (var card : data.get("rooms")) {
            assertThat(card.get("name").asText()).doesNotStartWith("Phòng mẫu ");
            assertThat(card.get("availableRoomsCount").asInt()).isPositive();
            assertThat(card.get("basePricePerNight").decimalValue()).isLessThan(BigDecimal.valueOf(3000000));
        }
        var payload = data.at("/actions/0/payload");
        var created = mvc.perform(post(draftsUrl).header(AUTHORIZATION, token).contentType(APPLICATION_JSON)
                        .header("Idempotency-Key", UUID.randomUUID().toString()).content(json.writeValueAsBytes(payload)))
                .andExpect(status().isOk()).andReturn().getResponse();
        var draftId = json.readTree(created.getContentAsByteArray()).at("/data/draftId").asText();
        mvc.perform(get(draftsUrl + "/" + draftId).header(AUTHORIZATION, token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.roomTypeId").value(payload.get("roomTypeId").asText()))
                .andExpect(jsonPath("$.data.checkInDate").value(checkIn.toString()))
                .andExpect(jsonPath("$.data.checkOutDate").value(checkOut.toString()))
                .andExpect(jsonPath("$.data.adults").value(2)).andExpect(jsonPath("$.data.children").value(0));
        assertThat(countBookings(customer.getId())).isZero();
    }

    @Test
    void scopesDraftIdempotencyAndConfirmationToTheAuthenticatedOwner() {
        String first = owner();
        String other = owner();
        String key = UUID.randomUUID().toString();
        var selected = selection();
        var a = drafts.create(first, key, selected);
        assertThat(drafts.create(first, key, selected).getDraftId()).isEqualTo(a.getDraftId());
        assertThat(drafts.create(other, key, selected).getDraftId()).isNotEqualTo(a.getDraftId());
        assertThat(a.getEstimatedBaseTotal()).isEqualByComparingTo(NIGHTLY_RATE.multiply(BigDecimal.valueOf(2)));
        assertThat(a.getEstimatedDeposit()).isEqualByComparingTo("942074");
        assertThat(a.getBookingId()).isNull();
        assertThat(countBookings(first)).isZero();

        var changed = new BookingDraftRequest(roomType.getId(), checkIn, checkOut, 3, 0);
        assertError(AssistantErrorCode.DRAFT_SELECTION_CHANGED, () -> drafts.create(first, key, changed));
        var confirm = confirmation(a, PaymentMethod.CASH);
        assertError(AssistantErrorCode.DRAFT_NOT_FOUND, () -> drafts.get(other, a.getDraftId()));
        assertError(AssistantErrorCode.DRAFT_NOT_FOUND, () -> drafts.confirm(other, a.getDraftId(), confirm));
        confirm.setConfirmed(false);
        assertError(CommonErrorCode.INVALID_REQUEST, () -> drafts.confirm(first, a.getDraftId(), confirm));
        confirm.setConfirmed(true);
        confirm.getBooking().getItems().getFirst().setAdults(3);
        assertError(AssistantErrorCode.DRAFT_SELECTION_CHANGED, () -> drafts.confirm(first, a.getDraftId(), confirm));
        assertThat(countBookings(first)).isZero();
    }

    @Test
    void rollsBackWhenThePriceChangesAndRechecksAvailabilityBeforeTheNextBooking() {
        String first = owner();
        String other = owner();
        var a = drafts.create(first, UUID.randomUUID().toString(), selection());
        var b = drafts.create(other, UUID.randomUUID().toString(), selection());
        var request = confirmation(a, PaymentMethod.CASH);
        var newRate = NIGHTLY_RATE.add(new BigDecimal("123000"));
        jdbc.update("UPDATE room_types SET base_price = ? WHERE id = ?", newRate, roomType.getId());

        assertError(AssistantErrorCode.DRAFT_PRICE_CHANGED, () -> drafts.confirm(first, a.getDraftId(), request));
        assertThat(drafts.get(first, a.getDraftId()).getBookingId()).isNull();
        assertThat(countBookings(first)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM guests WHERE user_id = ?", Long.class, first)).isZero();

        request.setExpectedTotal(newRate.multiply(BigDecimal.valueOf(2)));
        var booking = drafts.confirm(first, a.getDraftId(), request);
        assertThat(booking.getTotalAmount()).isEqualByComparingTo(request.getExpectedTotal());
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertError(BookingErrorCode.ROOM_NOT_AVAILABLE,
                () -> drafts.confirm(other, b.getDraftId(), confirmation(b, PaymentMethod.CASH)));
        assertThat(drafts.get(other, b.getDraftId()).getBookingId()).isNull();
    }

    @Test
    void commitsOneBookingUnderConcurrentConfirmationAndResumesTheSamePendingPayment() throws Exception {
        String user = owner();
        var draft = drafts.create(user, null, selection());
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                return drafts.confirm(user, draft.getDraftId(), confirmation(draft, PaymentMethod.VN_PAY));
            });
            var second = executor.submit(() -> {
                assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                return drafts.confirm(user, draft.getDraftId(), confirmation(draft, PaymentMethod.VN_PAY));
            });
            start.countDown();
            var booking = first.get(15, TimeUnit.SECONDS);
            assertThat(second.get(15, TimeUnit.SECONDS).getBookingId()).isEqualTo(booking.getBookingId());
            assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING);
            assertThat(booking.getDepositAmount()).isEqualByComparingTo(draft.getEstimatedDeposit());
            assertThat(countBookings(user)).isEqualTo(1);
            assertThat(charges.findByBookingIdAndDeletedFalse(booking.getBookingId())).hasSize(1);
            assertThat(payments.findByBookingIdAndDeletedFalse(booking.getBookingId())).isEmpty();

            expire(draft);
            assertThat(drafts.get(user, draft.getDraftId()).getBookingId()).isEqualTo(booking.getBookingId());
            assertThat(drafts.confirm(user, draft.getDraftId(), confirmation(draft, PaymentMethod.VN_PAY)).getBookingId())
                    .isEqualTo(booking.getBookingId());
        }
    }

    @Test
    void rejectsAnExpiredOpenDraftAndExposesOnlyReadOnlyToolsToGemini() {
        String user = owner();
        var draft = drafts.create(user, null, selection());
        expire(draft);
        assertError(AssistantErrorCode.DRAFT_NOT_FOUND, () -> drafts.get(user, draft.getDraftId()));
        assertError(AssistantErrorCode.DRAFT_NOT_FOUND,
                () -> drafts.confirm(user, draft.getDraftId(), confirmation(draft, PaymentMethod.CASH)));
        assertThat(countBookings(user)).isZero();

        assertThat(Arrays.stream(tools.newSession().callbacks()).map(callback -> callback.getToolDefinition().name()))
                .containsExactlyInAnyOrder("searchAvailableRooms", "getRoomCategories", "getRoomTypes",
                        "getRoomDetails", "getHotelPolicy");
    }

    @Test
    void rollsBackAnInsufficientWalletPaymentAndDebitsExactlyOnceAfterConfirmation() {
        String user = owner();
        var draft = drafts.create(user, null, selection());
        var request = confirmation(draft, PaymentMethod.WALLET);
        assertError(BillingErrorCode.INSUFFICIENT_WALLET_BALANCE, () -> drafts.confirm(user, draft.getDraftId(), request));
        assertThat(drafts.get(user, draft.getDraftId()).getBookingId()).isNull();
        assertThat(countBookings(user)).isZero();

        var initialBalance = new BigDecimal("4000000");
        wallets.saveAndFlush(GuestWallet.builder().userId(user).balance(initialBalance).build());
        var booking = drafts.confirm(user, draft.getDraftId(), request);
        assertThat(drafts.confirm(user, draft.getDraftId(), request).getBookingId()).isEqualTo(booking.getBookingId());
        assertThat(countBookings(user)).isEqualTo(1);
        var wallet = wallets.findByUserIdAndDeletedFalse(user).orElseThrow();
        assertThat(wallet.getBalance()).isEqualByComparingTo(initialBalance.subtract(draft.getEstimatedDeposit()));
        assertThat(payments.findByBookingIdAndDeletedFalse(booking.getBookingId())).hasSize(1);
    }

    @Test
    void confirmationEndpointRequiresTheGuestRoleOwnershipAndAnExplicitConfirmation() throws Exception {
        User customer = webUser(Role.GUEST);
        User other = webUser(Role.GUEST);
        User staff = webUser(Role.RECEPTIONIST);
        var draft = drafts.create(customer.getId(), null, selection());
        String url = "/api/v1/assistant/booking-drafts/" + draft.getDraftId() + "/confirm";
        var request = confirmation(draft, PaymentMethod.CASH);
        String payload = json.writeValueAsString(request);

        mvc.perform(post(url).contentType(APPLICATION_JSON).content(payload)).andExpect(status().isUnauthorized());
        mvc.perform(post(url).header(AUTHORIZATION, bearer(staff)).contentType(APPLICATION_JSON).content(payload))
                .andExpect(status().isForbidden());
        mvc.perform(post(url).header(AUTHORIZATION, bearer(other)).contentType(APPLICATION_JSON).content(payload))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(9006));
        request.setConfirmed(false);
        mvc.perform(post(url).header(AUTHORIZATION, bearer(customer)).contentType(APPLICATION_JSON)
                        .content(json.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
        assertThat(countBookings(customer.getId())).isZero();
        mvc.perform(post(url).header(AUTHORIZATION, bearer(customer)).contentType(APPLICATION_JSON).content(payload))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CONFIRMED"));
        assertThat(countBookings(customer.getId())).isEqualTo(1);
    }

    @Test
    void bookingLookupAndPaymentHandoffRequireOwnership() throws Exception {
        User customer = webUser(Role.GUEST);
        User other = webUser(Role.GUEST);
        guests.saveAndFlush(Guest.builder().userId(other.getId()).fullName("Other draft customer")
                .phoneNumber("0900000001").idType(IdType.PASSPORT).idNumber("IT-" + other.getId()).build());
        var draft = drafts.create(customer.getId(), null, selection());
        var booking = drafts.confirm(customer.getId(), draft.getDraftId(), confirmation(draft, PaymentMethod.VN_PAY));
        String bookingPath = "/api/v1/bookings/my/" + booking.getBookingId();
        String paymentPath = "/api/v1/billing/vnpay/create-payment-url";
        String deposit = json.writeValueAsString(java.util.Map.of("bookingCode", booking.getBookingCode(), "paymentType", "DEPOSIT"));

        mvc.perform(get(bookingPath).header(AUTHORIZATION, bearer(other)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(3001));
        mvc.perform(get("/api/v1/bookings/my/" + UUID.randomUUID()).header(AUTHORIZATION, bearer(other)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(3001));
        mvc.perform(post(bookingPath + "/cancel").header(AUTHORIZATION, bearer(other))
                        .contentType(APPLICATION_JSON).content("{\"reason\":\"Test authorization\"}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(3001));
        mvc.perform(post(paymentPath).header(AUTHORIZATION, bearer(other)).contentType(APPLICATION_JSON).content(deposit))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(5001));
        assertThat(payments.findByBookingIdAndDeletedFalse(booking.getBookingId())).isEmpty();
        mvc.perform(get(bookingPath).header(AUTHORIZATION, bearer(customer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PENDING"));
        var handoff = mvc.perform(post(paymentPath).header(AUTHORIZATION, bearer(customer))
                        .contentType(APPLICATION_JSON).content(deposit))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentType").value("DEPOSIT"))
                .andReturn();
        String paymentUrl = json.readTree(handoff.getResponse().getContentAsString()).path("data").path("paymentUrl").asText();
        assertThat(paymentUrl).startsWith("https://sandbox.vnpaytest.vn/").contains("vnp_Amount=94207400", "vnp_SecureHash=");
        assertThat(payments.findByBookingIdAndDeletedFalse(booking.getBookingId()))
                .singleElement().satisfies(payment -> assertThat(payment.getPaymentStatus().name()).isEqualTo("PENDING"));
    }

    private BookingDraftRequest selection() {
        return new BookingDraftRequest(roomType.getId(), checkIn, checkOut, 2, 0);
    }

    private BookingDraftConfirmRequest confirmation(BookingDraftResponse draft, PaymentMethod method) {
        var request = new BookingDraftConfirmRequest();
        request.setConfirmed(true);
        request.setExpectedTotal(draft.getEstimatedBaseTotal());
        request.setBooking(GuestBookingCreateRequest.builder().checkInDate(checkIn).checkOutDate(checkOut)
                .fullName("Booking draft integration").phoneNumber("0900000000")
                .idType(IdType.PASSPORT).idNumber("IT-" + draft.getDraftId()).paymentMethod(method)
                .items(List.of(BookingItemRequest.builder().roomTypeId(roomType.getId()).adults(2).children(0).build()))
                .build());
        return request;
    }

    private String owner() {
        String user = UUID.randomUUID().toString();
        owners.add(user);
        return user;
    }

    private User webUser(Role role) {
        String name = "draft-it-" + UUID.randomUUID();
        User user = users.saveAndFlush(User.builder().username(name).password("unused-test-password")
                .email(name + "@example.test").fullName("Draft test").roles(Set.of(role)).build());
        owners.add(user.getId());
        webUsers.add(user.getId());
        return user;
    }

    private String bearer(User user) {
        return "Bearer " + tokens.generateAccessToken(CustomUserDetails.build(user));
    }

    private long countBookings(String owner) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM bookings b JOIN guests g ON g.id = b.guest_id WHERE g.user_id = ?
                """, Long.class, owner);
    }

    private void expire(BookingDraftResponse draft) {
        jdbc.update("UPDATE assistant_booking_drafts SET expires_at = current_timestamp - interval '1 minute' WHERE id = ?",
                draft.getDraftId());
    }

    private static void assertError(ErrorCode expected, Runnable action) {
        var error = catchThrowableOfType(action::run, BusinessException.class);
        assertThat(error).isNotNull();
        assertThat(error.getErrorCode()).isEqualTo(expected);
    }
}
