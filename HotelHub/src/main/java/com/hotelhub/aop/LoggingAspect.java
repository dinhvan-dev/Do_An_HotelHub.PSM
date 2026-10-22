package com.hotelhub.aop;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Arrays;

@Slf4j
@Aspect
@Component
public class LoggingAspect {

    /**
     * Bắt các method được đánh dấu @LogActivity
     */
    @Around("@annotation(logActivity)")
    public Object logBusinessActivity(ProceedingJoinPoint joinPoint, LogActivity logActivity) throws Throwable {
        long startTime = System.currentTimeMillis();
        String username = getCurrentUsername();
        String methodName = joinPoint.getSignature().toShortString();
        Object[] args = joinPoint.getArgs();

        try {
            Object result = joinPoint.proceed();
            long duration = System.currentTimeMillis() - startTime;

            log.info("🔔 [AUDIT SUCCESS] User: '{}' | Action: '{}' ({}) | Method: {} | Duration: {}ms | Params: {}",
                    username, logActivity.action(), logActivity.description(), methodName, duration, Arrays.toString(args));

            return result;
        } catch (Throwable ex) {
            long duration = System.currentTimeMillis() - startTime;
            log.error("❌ [AUDIT FAILED] User: '{}' | Action: '{}' ({}) | Method: {} | Duration: {}ms | Reason: {}",
                    username, logActivity.action(), logActivity.description(), methodName, duration, ex.getMessage());
            throw ex;
        }
    }

    /**
     * Lấy username từ SecurityContext (nếu chưa đăng nhập sẽ là ANONYMOUS)
     */
    private String getCurrentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return "ANONYMOUS";
        }
        return auth.getName();
    }
}