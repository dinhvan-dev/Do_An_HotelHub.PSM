package com.hotelhub.booking.scheduler;

import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.repository.BookingRepository;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBlockingQueue;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Slf4j
@Component
@RequiredArgsConstructor
public class BookingExpirationWorker {
    private final RedissonClient redissonClient;
    private final BookingRepository bookingRepository;
    private final ExecutorService executorService = Executors.newSingleThreadExecutor();

    @PostConstruct
    public void init()
    {
        executorService.submit(this::listenForExpiredBooking);
    }

    private void listenForExpiredBooking()
    {
        RBlockingQueue<String> queue = redissonClient.getBlockingQueue("queue:booking:pending-expiration");
        log.info("🚀 [BookingExpirationWorker] Đã khởi động luồng tự động hủy đơn sau 5 phút giữ chỗ");

        while (!Thread.currentThread().isInterrupted())
        {
            try {
                String bookingId = queue.take();

                bookingRepository.findByIdAndDeletedFalse(bookingId).ifPresent(booking -> {
                    if (booking.getStatus() == BookingStatus.PENDING)
                    {
                        booking.setStatus(BookingStatus.CANCELLED);
                        booking.setCancelReason("Hệ thống tự động hủy do hết 5 phút giữ chỗ mà không thanh toán cọc");
                        booking.setCancelledAt(Instant.now());
                        bookingRepository.save(booking);
                        log.info("🔔 [Redisson Worker] Đã hủy đơn quá hạn 5 phút: {}, phòng đã mở lại cho khách khác!", booking.getBookingCode());
                    }
                });
            }
            catch (InterruptedException e)
            {
                Thread.currentThread().interrupt();
                log.warn("[BookingExpirationWorker] Luồng lắng nghe bị ngắt");
            }
            catch (Exception e)
            {
                log.error("[BookingExpirationWorker] Lỗi xử lý đơn hết hạn: {}", e.getMessage());
            }
        }
    }

    @PreDestroy
    public void cleanup()
    {
        executorService.shutdownNow();
    }

}
