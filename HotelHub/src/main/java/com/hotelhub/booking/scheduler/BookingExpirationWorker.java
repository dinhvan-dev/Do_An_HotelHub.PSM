package com.hotelhub.booking.scheduler;

import com.hotelhub.billing.domain.Payment;
import com.hotelhub.billing.enums.PaymentStatus;
import com.hotelhub.billing.repository.PaymentRepository;
import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.repository.BookingRepository;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBlockingQueue;
import org.redisson.api.RedissonClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Slf4j
@Component
@RequiredArgsConstructor
public class BookingExpirationWorker {

    private final RedissonClient redissonClient;
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final TransactionTemplate transactionTemplate;
    private final ExecutorService executorService = Executors.newSingleThreadExecutor();

    public static final String EXPIRATION_QUEUE = "queue:booking:pending-expiration";

    @PostConstruct
    public void init() {
        executorService.submit(this::listenForExpiredBooking);
    }

    /**
     * Luồng nền lắng nghe hàng đợi trễ Redisson:
     * CHÍNH XÁC TỪNG GIÂY - TIÊU THỤ 0% CPU KHI CHƯA ĐẾN HẠN
     */
    private void listenForExpiredBooking() {
        RBlockingQueue<String> queue = redissonClient.getBlockingQueue(EXPIRATION_QUEUE);
        log.info("🚀 [BookingExpirationWorker] Đã khởi động luồng Redisson Delayed Queue tự động hủy đơn sau 5 phút giữ chỗ");

        while (!Thread.currentThread().isInterrupted()) {
            try {
                // Lệnh take() sẽ block ngủ cho tới khi đúng 5 phút trôi qua (0% CPU)
                String bookingId = queue.take();
                cancelExpiredBooking(bookingId, "Hệ thống tự động hủy do hết 5 phút giữ chỗ mà không hoàn tất thanh toán cọc");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("[BookingExpirationWorker] Luồng lắng nghe hàng đợi bị ngắt");
            } catch (Exception e) {
                log.error("[BookingExpirationWorker] Lỗi xử lý đơn hết hạn: {}", e.getMessage(), e);
            }
        }
    }

    /**
     * Hủy đơn và dọn dẹp các phiên thanh toán PENDING sang FAILED.
     * Dùng TransactionTemplate để tránh lỗi @Transactional self-invocation khi gọi từ luồng nền.
     */
    public void cancelExpiredBooking(String bookingId, String reason) {
        transactionTemplate.executeWithoutResult(status ->
                bookingRepository.findByIdAndDeletedFalse(bookingId).ifPresent(booking -> {
                    if (booking.getStatus() == BookingStatus.PENDING) {
                        // 1. Cập nhật Booking sang CANCELLED
                        booking.setStatus(BookingStatus.CANCELLED);
                        booking.setCancelReason(reason);
                        booking.setCancelledAt(Instant.now());
                        bookingRepository.save(booking);

                        // 2. Cập nhật các bản ghi Payment PENDING của đơn này sang FAILED
                        List<Payment> pendingPayments = paymentRepository.findByBookingIdAndDeletedFalse(booking.getId())
                                .stream()
                                .filter(p -> p.getPaymentStatus() == PaymentStatus.PENDING)
                                .toList();

                        for (Payment p : pendingPayments) {
                            p.setPaymentStatus(PaymentStatus.FAILED);
                            p.setNote("Phiên thanh toán bị hủy do hết hạn 5 phút giữ chỗ");
                            paymentRepository.save(p);
                        }

                        log.info("🔔 [Redisson Worker] Đã hủy đơn và phiên thanh toán quá hạn 5 phút: {}. Phòng đã được mở lại cho khách khác!",
                                booking.getBookingCode());
                    }
                })
        );
    }

    /**
     * LƯỚI BẢO HIỂM DỰ PHÒNG: Quét 30 phút một lần trực tiếp dưới DB để xử lý các đơn bị sót do máy chủ restart
     */
    @Scheduled(cron = "0 */30 * * * *")
    public void cleanupStalePendingBookingsFallback() {
        Instant threshold = Instant.now().minus(15, ChronoUnit.MINUTES);
        List<Booking> staleBookings = bookingRepository
                .findByStatusAndDeletedFalseAndCreatedAtBefore(BookingStatus.PENDING, threshold);

        if (!staleBookings.isEmpty()) {
            log.warn("🧹 [Fallback Sweeper] Phát hiện {} đơn PENDING quá hạn bị sót lại, tiến hành dọn dẹp...", staleBookings.size());
            for (Booking b : staleBookings) {
                cancelExpiredBooking(b.getId(), "Hủy đơn quá hạn bởi tiến trình quét dọn dự phòng");
            }
        }
    }

    @PreDestroy
    public void cleanup() {
        executorService.shutdownNow();
    }
}