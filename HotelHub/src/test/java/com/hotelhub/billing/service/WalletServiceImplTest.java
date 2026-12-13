package com.hotelhub.billing.service;

import com.hotelhub.billing.config.VnPayConfig;
import com.hotelhub.billing.constant.BillingConstants;
import com.hotelhub.billing.domain.GuestWallet;
import com.hotelhub.billing.domain.Payment;
import com.hotelhub.billing.domain.WalletTransaction;
import com.hotelhub.billing.dto.response.VnPayExecutionResult;
import com.hotelhub.billing.enums.PaymentMethod;
import com.hotelhub.billing.enums.PaymentStatus;
import com.hotelhub.billing.enums.PaymentType;
import com.hotelhub.billing.enums.WalletTransactionStatus;
import com.hotelhub.billing.enums.WalletTransactionType;
import com.hotelhub.billing.exception.BillingErrorCode;
import com.hotelhub.billing.repository.GuestWalletRepository;
import com.hotelhub.billing.repository.PaymentRepository;
import com.hotelhub.billing.repository.PaymentSummaryProjection;
import com.hotelhub.billing.repository.WalletTransactionRepository;
import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.dto.request.BookingCancelRequest;
import com.hotelhub.booking.dto.response.BookingDetailResponse;
import com.hotelhub.booking.mapper.BookingMapper;
import com.hotelhub.booking.repository.BookingItemRepository;
import com.hotelhub.booking.repository.BookingRepository;
import com.hotelhub.booking.service.BookingServiceImpl;
import com.hotelhub.booking.service.RoomAutoAssigner;
import com.hotelhub.booking.statemachine.BookingStateValidator;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.guest.domain.Guest;
import com.hotelhub.guest.repository.GuestRepository;
import com.hotelhub.guest.service.GuestService;
import com.hotelhub.housekeeping.service.HousekeepingService;
import com.hotelhub.property.mapper.PropertyMapper;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WalletServiceImplTest {

    private GuestWalletRepository walletRepository;
    private WalletTransactionRepository walletTransactionRepository;
    private GuestRepository guestRepository;
    private PaymentRepository paymentRepository;
    private RedissonClient redissonClient;
    private TransactionTemplate transactionTemplate;
    private WalletServiceImpl walletService;

    @BeforeEach
    void setUp() throws Exception {
        walletRepository = mock(GuestWalletRepository.class);
        walletTransactionRepository = mock(WalletTransactionRepository.class);
        guestRepository = mock(GuestRepository.class);
        paymentRepository = mock(PaymentRepository.class);
        redissonClient = mock(RedissonClient.class);
        transactionTemplate = mock(TransactionTemplate.class);
        VnPayConfig vnPayConfig = new VnPayConfig();

        when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(null);
        });

        RLock mockLock = mock(RLock.class);
        when(mockLock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        when(mockLock.tryLock(anyLong(), any(TimeUnit.class))).thenReturn(true);
        when(mockLock.isHeldByCurrentThread()).thenReturn(true);
        when(redissonClient.getLock(anyString())).thenReturn(mockLock);

        when(walletRepository.save(any(GuestWallet.class))).thenAnswer(inv -> inv.getArgument(0));
        when(walletTransactionRepository.save(any(WalletTransaction.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        walletService = new WalletServiceImpl(
                walletRepository,
                walletTransactionRepository,
                guestRepository,
                paymentRepository,
                redissonClient,
                transactionTemplate,
                vnPayConfig
        );
    }

    @Test
    void completeTopUpFromVnPayCreditsWalletOnceAndIsIdempotent() {
        GuestWallet wallet = GuestWallet.builder()
                .walletId("w-1")
                .userId("user-1")
                .guestId("guest-1")
                .balance(BigDecimal.valueOf(200_000))
                .build();

        WalletTransaction pendingTx = WalletTransaction.builder()
                .transactionId("wtx-1")
                .walletId("w-1")
                .userId("user-1")
                .guestId("guest-1")
                .transactionCode("WTOP-12345678_1700000000")
                .type(WalletTransactionType.TOP_UP)
                .status(WalletTransactionStatus.PENDING)
                .amount(BigDecimal.valueOf(500_000))
                .balanceBefore(BigDecimal.valueOf(200_000))
                .balanceAfter(BigDecimal.valueOf(200_000))
                .build();

        when(walletTransactionRepository.findByTransactionCodeAndDeletedFalse("WTOP-12345678_1700000000"))
                .thenReturn(Optional.of(pendingTx));
        when(walletRepository.findById("w-1")).thenReturn(Optional.of(wallet));

        // Lần 1 (IPN hoặc Return tới trước): cộng đúng 500,000 vào ví
        VnPayExecutionResult first = walletService.completeTopUpFromVnPay(
                "WTOP-12345678_1700000000",
                BigDecimal.valueOf(500_000),
                BillingConstants.VNP_CODE_SUCCESS,
                "14499888",
                "NCB"
        );

        assertTrue(first.isSuccess());
        assertTrue(first.isWalletTopUp());
        assertEquals(BillingConstants.VNP_CODE_SUCCESS, first.getResponseCode());
        assertEquals(0, BigDecimal.valueOf(700_000).compareTo(wallet.getBalance()));
        assertEquals(WalletTransactionStatus.COMPLETED, pendingTx.getStatus());
        assertEquals(0, BigDecimal.valueOf(200_000).compareTo(pendingTx.getBalanceBefore()));
        assertEquals(0, BigDecimal.valueOf(700_000).compareTo(pendingTx.getBalanceAfter()));

        // Lần 2 (Return/IPN gọi lặp): idempotent, KHÔNG cộng tiền lần 2
        VnPayExecutionResult second = walletService.completeTopUpFromVnPay(
                "WTOP-12345678_1700000000",
                BigDecimal.valueOf(500_000),
                BillingConstants.VNP_CODE_SUCCESS,
                "14499888",
                "NCB"
        );

        assertTrue(second.isSuccess());
        assertTrue(second.isWalletTopUp());
        assertEquals(BillingConstants.VNP_CODE_ALREADY_CONFIRMED, second.getResponseCode());
        assertEquals(0, BigDecimal.valueOf(700_000).compareTo(wallet.getBalance()));
    }

    @Test
    void debitForBookingDeductsBalanceAndWritesWalletPayment() {
        Guest guest = Guest.builder().guestId("guest-1").userId("user-1").build();
        GuestWallet wallet = GuestWallet.builder()
                .walletId("w-1")
                .userId("user-1")
                .guestId("guest-1")
                .balance(BigDecimal.valueOf(1_000_000))
                .build();

        when(guestRepository.findByIdAndDeletedFalse("guest-1")).thenReturn(Optional.of(guest));
        when(walletRepository.findByUserIdAndDeletedFalse("user-1")).thenReturn(Optional.of(wallet));

        Payment payment = walletService.debitForBooking(
                "guest-1", "bk-1", "BK-20261210-0001",
                BigDecimal.valueOf(300_000), PaymentType.DEPOSIT, "Đặt cọc 30% bằng Ví"
        );

        assertEquals(0, BigDecimal.valueOf(700_000).compareTo(wallet.getBalance()));
        assertEquals(PaymentMethod.WALLET, payment.getPaymentMethod());
        assertEquals(PaymentType.DEPOSIT, payment.getPaymentType());
        assertEquals(PaymentStatus.COMPLETED, payment.getPaymentStatus());
        assertEquals(0, BigDecimal.valueOf(300_000).compareTo(payment.getAmount()));

        ArgumentCaptor<WalletTransaction> txCaptor = ArgumentCaptor.forClass(WalletTransaction.class);
        verify(walletTransactionRepository).save(txCaptor.capture());
        assertEquals(WalletTransactionType.BOOKING_PAYMENT, txCaptor.getValue().getType());
        assertEquals(0, BigDecimal.valueOf(1_000_000).compareTo(txCaptor.getValue().getBalanceBefore()));
        assertEquals(0, BigDecimal.valueOf(700_000).compareTo(txCaptor.getValue().getBalanceAfter()));
    }

    @Test
    void debitForBookingRejectsWhenBalanceInsufficient() {
        Guest guest = Guest.builder().guestId("guest-1").userId("user-1").build();
        GuestWallet wallet = GuestWallet.builder()
                .walletId("w-1")
                .userId("user-1")
                .guestId("guest-1")
                .balance(BigDecimal.valueOf(150_000))
                .build();

        when(guestRepository.findByIdAndDeletedFalse("guest-1")).thenReturn(Optional.of(guest));
        when(walletRepository.findByUserIdAndDeletedFalse("user-1")).thenReturn(Optional.of(wallet));

        BusinessException ex = assertThrows(BusinessException.class, () -> walletService.debitForBooking(
                "guest-1", "bk-1", "BK-20261210-0001",
                BigDecimal.valueOf(300_000), PaymentType.DEPOSIT, null
        ));

        assertEquals(BillingErrorCode.INSUFFICIENT_WALLET_BALANCE, ex.getErrorCode());
        assertEquals(0, BigDecimal.valueOf(150_000).compareTo(wallet.getBalance()));
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void creditRefundForBookingCreditsWalletAndPreventsOverRefund() {
        Guest guest = Guest.builder().guestId("guest-1").userId("user-1").build();
        GuestWallet wallet = GuestWallet.builder()
                .walletId("w-1")
                .userId("user-1")
                .guestId("guest-1")
                .balance(BigDecimal.valueOf(100_000))
                .build();

        PaymentSummaryProjection summary = mock(PaymentSummaryProjection.class);
        when(summary.getGrossPaid()).thenReturn(BigDecimal.valueOf(300_000));
        when(summary.getTotalRefunded()).thenReturn(BigDecimal.ZERO);

        when(guestRepository.findByIdAndDeletedFalse("guest-1")).thenReturn(Optional.of(guest));
        when(walletRepository.findByUserIdAndDeletedFalse("user-1")).thenReturn(Optional.of(wallet));
        when(paymentRepository.getPaymentSummaryByBookingId("bk-1")).thenReturn(summary);

        // Vượt quá thực thu (300,000) -> bị chặn
        BusinessException overEx = assertThrows(BusinessException.class, () -> walletService.creditRefundForBooking(
                "guest-1", "bk-1", "BK-20261210-0001",
                BigDecimal.valueOf(350_000), "Test over refund"
        ));
        assertEquals(BillingErrorCode.PAYMENT_AMOUNT_INVALID, overEx.getErrorCode());

        // Hoàn hợp lệ 300,000 -> cộng vào ví (100k -> 400k) và ghi Payment REFUND COMPLETED
        Payment refund = walletService.creditRefundForBooking(
                "guest-1", "bk-1", "BK-20261210-0001",
                BigDecimal.valueOf(300_000), "Hủy trước 24h"
        );
        assertEquals(0, BigDecimal.valueOf(400_000).compareTo(wallet.getBalance()));
        assertEquals(PaymentMethod.WALLET, refund.getPaymentMethod());
        assertEquals(PaymentType.REFUND, refund.getPaymentType());
        assertEquals(PaymentStatus.COMPLETED, refund.getPaymentStatus());
    }

    @Test
    void cancelMyBookingRefundsEarlyPaymentsAndRetainsOneNightFeeForLateCancellation() {
        BookingRepository bookingRepo = mock(BookingRepository.class);
        GuestRepository guestRepo = mock(GuestRepository.class);
        PaymentRepository payRepo = mock(PaymentRepository.class);
        WalletService mockWalletService = mock(WalletService.class);
        BookingMapper bookingMapper = mock(BookingMapper.class);

        BookingServiceImpl bookingService = new BookingServiceImpl(
                bookingRepo,
                mock(BookingItemRepository.class),
                guestRepo,
                mock(GuestService.class),
                mock(RoomTypeRepository.class),
                mock(RoomRepository.class),
                bookingMapper,
                mock(PropertyMapper.class),
                new BookingStateValidator(),
                mock(BillingService.class),
                mockWalletService,
                payRepo,
                new RoomAutoAssigner(),
                mock(RedissonClient.class),
                mock(KafkaTemplate.class),
                mock(HousekeepingService.class),
                mock(TransactionTemplate.class),
                null
        );

        Guest guest = Guest.builder().guestId("guest-1").userId("user-1").build();
        when(guestRepo.findByUserIdAndDeletedFalse("user-1")).thenReturn(Optional.of(guest));
        when(bookingRepo.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));
        when(bookingMapper.toDetailResponse(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            return BookingDetailResponse.builder()
                    .bookingId(b.getId())
                    .bookingCode(b.getBookingCode())
                    .status(b.getStatus())
                    .items(List.of())
                    .build();
        });
        when(payRepo.sumNetPaidAmountByBookingId(anyString())).thenReturn(BigDecimal.ZERO);

        BookingCancelRequest cancelReq = new BookingCancelRequest();
        cancelReq.setReason("Thay đổi lịch trình");

        // Case 1: Hủy trước check-in >= 24h (check-in sau 5 ngày), đã cọc 300,000 -> hoàn 100% (300,000)
        Booking farBooking = Booking.builder()
                .bookingId("bk-far")
                .bookingCode("BK-FAR")
                .guestId("guest-1")
                .status(BookingStatus.CONFIRMED)
                .checkInDate(LocalDate.now().plusDays(5))
                .checkOutDate(LocalDate.now().plusDays(7))
                .items(List.of())
                .build();
        PaymentSummaryProjection paid300k = mock(PaymentSummaryProjection.class);
        when(paid300k.getGrossPaid()).thenReturn(BigDecimal.valueOf(300_000));
        when(paid300k.getTotalRefunded()).thenReturn(BigDecimal.ZERO);
        when(bookingRepo.findOwnedForUpdate("bk-far", "guest-1")).thenReturn(Optional.of(farBooking));
        when(payRepo.getPaymentSummaryByBookingId("bk-far")).thenReturn(paid300k);

        BookingDetailResponse farResp = bookingService.cancelMyBooking("user-1", "bk-far", cancelReq);
        assertEquals(0, BigDecimal.valueOf(300_000).compareTo(farResp.getRefundedToWalletAmount()));
        verify(mockWalletService).creditRefundForBooking(
                eq("guest-1"), eq("bk-far"), eq("BK-FAR"),
                argThat(a -> a.compareTo(BigDecimal.valueOf(300_000)) == 0), anyString()
        );

        // Hủy trước 15 phút, đã cọc 300.000 cho hai đêm, phí 30% của một đêm 500.000.
        var arrival = java.time.ZonedDateTime.now(com.hotelhub.booking.domain.CheckInPolicy.ZONE).plusMinutes(15);
        Booking nearBooking = Booking.builder()
                .bookingId("bk-near")
                .bookingCode("BK-NEAR")
                .guestId("guest-1")
                .status(BookingStatus.CONFIRMED)
                .checkInDate(arrival.toLocalDate())
                .expectedCheckInTime(arrival.toLocalTime())
                .checkOutDate(arrival.toLocalDate().plusDays(2))
                .items(List.of(com.hotelhub.booking.domain.BookingItem.builder()
                        .nightlyRate(BigDecimal.valueOf(500_000)).build()))
                .build();
        when(bookingRepo.findOwnedForUpdate("bk-near", "guest-1")).thenReturn(Optional.of(nearBooking));
        when(payRepo.getPaymentSummaryByBookingId("bk-near")).thenReturn(paid300k);

        BookingDetailResponse nearResp = bookingService.cancelMyBooking("user-1", "bk-near", cancelReq);
        assertEquals(0, BigDecimal.valueOf(150_000).compareTo(nearResp.getRefundedToWalletAmount()));
        verify(mockWalletService).creditRefundForBooking(
                eq("guest-1"), eq("bk-near"), eq("BK-NEAR"),
                argThat(a -> a.compareTo(BigDecimal.valueOf(150_000)) == 0), anyString()
        );

        // Case 3: Đơn chưa thanh toán (grossPaid = 0) -> hoàn 0, không gọi creditRefundForBooking
        Booking unpaidBooking = Booking.builder()
                .bookingId("bk-unpaid")
                .bookingCode("BK-UNPAID")
                .guestId("guest-1")
                .status(BookingStatus.PENDING)
                .checkInDate(LocalDate.now().plusDays(5))
                .checkOutDate(LocalDate.now().plusDays(6))
                .items(List.of())
                .build();
        PaymentSummaryProjection paidZero = mock(PaymentSummaryProjection.class);
        when(paidZero.getGrossPaid()).thenReturn(BigDecimal.ZERO);
        when(paidZero.getTotalRefunded()).thenReturn(BigDecimal.ZERO);
        when(bookingRepo.findOwnedForUpdate("bk-unpaid", "guest-1")).thenReturn(Optional.of(unpaidBooking));
        when(payRepo.getPaymentSummaryByBookingId("bk-unpaid")).thenReturn(paidZero);

        BookingDetailResponse unpaidResp = bookingService.cancelMyBooking("user-1", "bk-unpaid", cancelReq);
        assertEquals(0, BigDecimal.ZERO.compareTo(unpaidResp.getRefundedToWalletAmount()));
        verify(mockWalletService, never()).creditRefundForBooking(any(), eq("bk-unpaid"), any(), any(), any());
    }
}
