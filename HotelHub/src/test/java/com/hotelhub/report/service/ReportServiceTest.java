package com.hotelhub.report.service;

import com.hotelhub.billing.domain.BookingCharge;
import com.hotelhub.billing.domain.Payment;
import com.hotelhub.billing.enums.ChargeType;
import com.hotelhub.billing.enums.PaymentMethod;
import com.hotelhub.billing.enums.PaymentStatus;
import com.hotelhub.billing.enums.PaymentType;
import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingItem;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.common.config.JpaConfig;
import com.hotelhub.common.config.SecurityAuditorAware;
import com.hotelhub.common.domain.BaseEntity;
import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.report.dto.response.DailyRevenueResponse;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.auditing.AuditingHandler;
import org.springframework.data.auditing.CurrentDateTimeProvider;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(showSql = false, properties = {
        "spring.datasource.url=jdbc:h2:mem:reports;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop", "spring.sql.init.mode=never"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ReportService.class, JpaConfig.class, SecurityAuditorAware.class})
class ReportServiceTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final LocalDate today = LocalDate.now(ZONE);
    @Autowired EntityManager em;
    @Autowired ReportService service;
    @Autowired AuditingHandler auditing;

    private <T extends BaseEntity> T save(T entity, int offset) {
        // @CreatedDate ghi thời gian tại PrePersist, kể cả khi đã gọi setCreatedAt.
        Instant createdAt = today.plusDays(offset).atStartOfDay(ZONE).toInstant();
        auditing.setDateTimeProvider(() -> Optional.of(createdAt));
        try {
            em.persist(entity);
            assertThat(entity.getCreatedAt()).isEqualTo(createdAt);
            return entity;
        } finally {
            auditing.setDateTimeProvider(CurrentDateTimeProvider.INSTANCE);
        }
    }

    private RoomType inventory(int rooms) {
        RoomType type = save(RoomType.builder().name("Garden").code("GD").maxOccupancy(2)
                .basePrice(BigDecimal.TEN).build(), -30);
        for (int i = 0; i < rooms; i++) {
            save(Room.builder().roomType(type).roomNumber("A" + i).build(), -30);
        }
        return type;
    }

    private Booking stay(RoomType type, BookingStatus status, int first, int end, long rate) {
        Booking booking = save(Booking.builder().bookingCode(UUID.randomUUID().toString().substring(0, 12))
                .status(status).guestId("guest").checkInDate(today.plusDays(first))
                .checkOutDate(today.plusDays(end)).build(), -20);
        BookingItem item = BookingItem.builder().roomTypeId(type.getId()).nightlyRate(BigDecimal.valueOf(rate)).build();
        booking.addItem(item);
        save(item, -20);
        return booking;
    }

    private void charge(Booking stay, ChargeType type, long amount, int day) {
        save(BookingCharge.builder().bookingId(stay.getId()).chargeType(type).description("Test")
                .amount(BigDecimal.valueOf(amount)).build(), day);
    }

    private void payment(Booking stay, PaymentType type, long amount, int day) {
        save(Payment.builder().bookingId(stay.getId()).paymentType(type).paymentStatus(PaymentStatus.COMPLETED)
                .paymentMethod(PaymentMethod.CASH).amount(BigDecimal.valueOf(amount)).build(), day);
    }

    @Test void separatesRoomNightsExtrasAndPaymentsIncludingCheckoutDay() {
        RoomType type = inventory(3);
        Booking stay = stay(type, BookingStatus.CHECKED_OUT, -2, 0, 5_000_000);
        charge(stay, ChargeType.ROOM_CHARGE, 10_000_000, -2);
        charge(stay, ChargeType.MINIBAR, 1_370_000, 0);
        charge(stay, ChargeType.OTHER, 1000, 1);
        payment(stay, PaymentType.DEPOSIT, 500_000, -2);
        payment(stay, PaymentType.REFUND, 600_000, 0);
        payment(stay, PaymentType.SETTLEMENT, 100_000, 1);
        for (BookingStatus status : new BookingStatus[]{BookingStatus.PENDING, BookingStatus.CONFIRMED,
                BookingStatus.NO_SHOW, BookingStatus.CANCELLED}) {
            charge(stay(type, status, -2, 1, 99), ChargeType.MINIBAR, 45, 0);
        }
        em.flush();
        em.clear();
        var report = service.getOverviewMetrics(3);
        assertThat(report.getRoomRevenue()).isEqualByComparingTo("10000000");
        assertThat(report.getServiceRevenue()).isEqualByComparingTo("1370000");
        assertThat(report.getTotalRevenue()).isEqualByComparingTo("11370000");
        assertThat(report.getNetPayments()).isEqualByComparingTo("-100000");
        assertThat(report.getTotalNightsSold()).isEqualTo(2);
        assertThat(report.getAvailableRoomNights()).isEqualTo(9);
        assertThat(report.getAdr()).isEqualByComparingTo("5000000");
        assertThat(report.getRevPar()).isEqualByComparingTo("1111111");
        assertThat(report.getDaily()).extracting(DailyRevenueResponse::getRoomsSold).containsExactly(1L, 1L, 0L);
        assertThat(report.getDaily().stream().map(DailyRevenueResponse::getRevenue)
                .reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo(report.getTotalRevenue());
        assertThat(service.getDailyReport(3)).usingRecursiveComparison().isEqualTo(report.getDaily());
        assertThat(service.getRevenueByRoomType(3)).usingRecursiveComparison().isEqualTo(report.getRoomTypes());
        assertThat(service.getOverviewMetrics(1).getAdr()).isZero();
        assertThat(service.getOverviewMetrics(1).getServiceRevenue()).isEqualByComparingTo("1370000");
    }

    @Test void clipsToPeriodAndActualDatesAndUsesTodaysMaintenanceOnly() {
        RoomType type = inventory(2);
        save(Room.builder().roomType(type).roomNumber("B").status(RoomStatus.MAINTENANCE).build(), -20);
        save(Room.builder().roomType(type).roomNumber("C").active(false).build(), -20);
        stay(type, BookingStatus.CHECKED_IN, -13, 2, 100);
        Booking early = stay(type, BookingStatus.CHECKED_OUT, -6, 1, 200);
        early.setActualCheckInDate(today.minusDays(3));
        early.setActualCheckOutDate(today.minusDays(1));
        stay(type, BookingStatus.CHECKED_IN, -1, 1, 500).getItems().getFirst().setDeleted(true);
        var report = service.getOverviewMetrics(7);
        assertThat(report.getDaily()).hasSize(7);
        assertThat(report.getDaily().getFirst().getDate()).isEqualTo(today.minusDays(6).toString());
        assertThat(report.getDaily().getLast().getAvailableRooms()).isEqualTo(2);
        assertThat(report.getAvailableRoomNights()).isEqualTo(20);
        assertThat(report.getTotalNightsSold()).isEqualTo(9);
        assertThat(report.getRoomRevenue()).isEqualByComparingTo("1100");
        assertThat(report.getRevenueGrowth()).isEqualTo(57.14);
        assertThat(report.getOccupancyRate()).isEqualTo(45);
        assertThat(report.getRevPar()).isEqualByComparingTo("55");
        assertThat(report.getRoomTypes().getFirst().getTotalRevenue()).isEqualByComparingTo("1100");
        assertThat(service.getOverviewMetrics(1).getRoomRevenue()).isEqualByComparingTo("100");
    }

    @Test void revParUsesFullPrecisionEvenWhenOccupancyIsVeryLow() {
        RoomType type = inventory(186);
        stay(type, BookingStatus.CHECKED_OUT, -2, 0, 5_685_000);
        var report = service.getOverviewMetrics(7);
        assertThat(report.getTotalNightsSold()).isEqualTo(2);
        assertThat(report.getAvailableRoomNights()).isEqualTo(1302);
        assertThat(report.getOccupancyRate()).isEqualTo(200.0 / 1302);
        assertThat(report.getAdr()).isEqualByComparingTo("5685000");
        assertThat(report.getRevPar()).isEqualByComparingTo("8733");
        assertThat(report.getTotalBookings()).isZero();
        assertThat(service.getOverviewMetrics(30).getTotalBookings()).isOne();
    }

    @Test void emptyInventoryHasNoDivisionErrors() {
        var report = service.getOverviewMetrics(30);
        assertThat(report.getDaily()).hasSize(30);
        assertThat(report.getOccupancyRate()).isZero();
        assertThat(report.getAdr()).isZero();
        assertThat(report.getRevPar()).isZero();
        assertThat(report.getRevenueGrowth()).isNull();
        assertThat(report.getRoomTypes()).isEmpty();
    }
}
