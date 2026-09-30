package com.hotelhub.common.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.lang.reflect.Method;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Cấu hình xử lý đa luồng bất đồng bộ (@Async) và lập lịch (@Scheduled) tập trung.
 * Cung cấp ThreadPoolTaskExecutor được kiểm soát giới hạn tài nguyên và bắt lỗi ngầm.
 */
@Slf4j
@Configuration
@EnableAsync
@EnableScheduling
public class AsyncConfig implements AsyncConfigurer {

    /**
     * Thread Pool chính cho các tác vụ bất đồng bộ thông thường trong toàn hệ thống.
     */
    @Override
    @Bean(name = "taskExecutor")
    public Executor getAsyncExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();

        // 1. Số thread luôn duy trì sẵn sàng trong pool
        executor.setCorePoolSize(5);

        // 2. Số thread tối đa khi hàng đợi bị đầy
        executor.setMaxPoolSize(20);

        // 3. Số tác vụ tối đa được xếp hàng đợi trước khi kích hoạt thêm thread mới
        executor.setQueueCapacity(200);

        // 4. Thời gian (giây) giải phóng thread dư thừa vượt mức corePool
        executor.setKeepAliveSeconds(60);

        // 5. Tiền tố đặt tên thread (rất hữu ích khi đọc file log xem luồng nào chạy)
        executor.setThreadNamePrefix("hotelhub-async-");

        // 6. Chính sách xử lý khi cả pool và queue đều đầy tải:
        // CallerRunsPolicy: Luồng gọi sẽ tự chạy tác vụ thay vì vứt bỏ task hoặc ném Exception sập app.
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());

        // 7. Chờ các tác vụ ngầm hoàn tất trước khi shutdown ứng dụng (Graceful Shutdown)
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);

        executor.initialize();
        return executor;
    }

    /**
     * Xử lý ngoại lệ cho các method @Async có kiểu trả về void.
     * Vì method void chạy ngầm không trả exception về Controller được, nếu không bắt ở đây lỗi sẽ bị "nuốt chửng".
     */
    @Override
    public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
        return new CustomAsyncExceptionHandler();
    }

    /**
     * Bộ bắt lỗi chi tiết cho các tác vụ Async
     */
    static class CustomAsyncExceptionHandler implements AsyncUncaughtExceptionHandler {
        @Override
        public void handleUncaughtException(Throwable throwable, Method method, Object... params) {
            log.error("Lỗi xảy ra trong tác vụ Async ngầm tại Method: [{}], Nguyên nhân: {}",
                    method.getName(), throwable.getMessage(), throwable);
            for (Object param : params) {
                log.error("Tham số đầu vào của method bị lỗi: {}", param);
            }
        }
    }
}