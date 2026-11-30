package com.hotelhub.billing.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.TimeZone;

@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "vnpay")
public class VnPayConfig {
    private String tmnCode;
    private String hashSecret;
    private String paymentUrl;
    private String returnUrl;
    private String version = "2.1.0";
    private String command = "pay";
    private String orderType = "other";

    private static final TimeZone VN_TIME_ZONE = TimeZone.getTimeZone("Asia/Ho_Chi_Minh");

    public static String getCurrentDateStr() {
        Calendar cld = Calendar.getInstance(VN_TIME_ZONE);
        SimpleDateFormat formatter = new SimpleDateFormat("yyyyMMddHHmmss");
        formatter.setTimeZone(VN_TIME_ZONE);
        return formatter.format(cld.getTime());
    }

    public static String getExpireDateStr(int minutes) {
        Calendar cld = Calendar.getInstance(VN_TIME_ZONE);
        SimpleDateFormat formatter = new SimpleDateFormat("yyyyMMddHHmmss");
        formatter.setTimeZone(VN_TIME_ZONE);
        cld.add(Calendar.MINUTE, minutes);
        return formatter.format(cld.getTime());
    }


}
