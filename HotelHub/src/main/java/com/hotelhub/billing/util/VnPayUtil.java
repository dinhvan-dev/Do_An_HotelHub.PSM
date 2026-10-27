package com.hotelhub.billing.util;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Slf4j
public class VnPayUtil {

    private VnPayUtil() {
        // Utility class không cho phép khởi tạo
    }

    /**
     * Thuật toán băm dữ liệu HMAC-SHA512 theo chuẩn quy định của VNPAY
     */
    public static String hmacSHA512(String key, String data) {
        try {
            if (key == null || data == null) {
                throw new IllegalArgumentException("Key và Data không được null khi băm HMAC-SHA512");
            }
            Mac hmac = Mac.getInstance("HmacSHA512");
            SecretKeySpec secretKey = new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA512");
            hmac.init(secretKey);
            byte[] hashBytes = hmac.doFinal(data.getBytes(StandardCharsets.UTF_8));

            StringBuilder hexString = new StringBuilder();
            for (byte b : hashBytes) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) {
                    hexString.append('0');
                }
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (Exception ex) {
            log.error("[VnPayUtil] Lỗi băm HMAC-SHA512: {}", ex.getMessage());
            return "";
        }
    }

    /**
     * Xây dựng URL thanh toán hoàn chỉnh bao gồm các tham số đã sắp xếp và chữ ký số vnp_SecureHash
     */
    public static String buildPaymentUrl(String baseUrl, Map<String, String> params, String secretKey) {
        // 1. Sắp xếp các tham số theo thứ tự a-z (ASCII)
        List<String> fieldNames = new ArrayList<>(params.keySet());
        Collections.sort(fieldNames);

        StringBuilder hashData = new StringBuilder();
        StringBuilder query = new StringBuilder();

        // 2. Duyệt qua từng tham số, URL Encode UTF-8 cả key và value
        for (String fieldName : fieldNames) {
            String fieldValue = params.get(fieldName);
            if (fieldValue != null && !fieldValue.trim().isEmpty()) {
                String encodedKey = URLEncoder.encode(fieldName, StandardCharsets.UTF_8);
                String encodedValue = URLEncoder.encode(fieldValue, StandardCharsets.UTF_8);

                hashData.append(encodedKey).append('=').append(encodedValue).append('&');
                query.append(encodedKey).append('=').append(encodedValue).append('&');
            }
        }

        // Bỏ ký tự '&' cuối cùng
        if (hashData.length() > 0) {
            hashData.setLength(hashData.length() - 1);
            query.setLength(query.length() - 1);
        }

        // 3. Tính toán chữ ký HMAC-SHA512 trên chuỗi hashData đã encode
        String secureHash = hmacSHA512(secretKey, hashData.toString());

        // 4. Ghép chữ ký vnp_SecureHash vào query string và tạo URL hoàn chỉnh
        query.append("&vnp_SecureHash=").append(secureHash);
        return baseUrl + "?" + query.toString();
    }

    /**
     * Xác thực tính toàn vẹn và nguồn gốc của dữ liệu nhận về từ VNPAY (IPN Webhook hoặc Return URL)
     */
    public static boolean verifySignature(Map<String, String> fields, String secureHash, String secretKey) {
        if (fields == null || secureHash == null || secretKey == null) {
            return false;
        }

        // 1. Loại bỏ các trường chữ ký ra khỏi danh sách cần băm lại
        Map<String, String> cleanFields = new HashMap<>(fields);
        cleanFields.remove("vnp_SecureHash");
        cleanFields.remove("vnp_SecureHashType");

        // 2. Sắp xếp các key còn lại theo thứ tự a-z (ASCII)
        List<String> fieldNames = new ArrayList<>(cleanFields.keySet());
        Collections.sort(fieldNames);

        StringBuilder hashData = new StringBuilder();
        for (String fieldName : fieldNames) {
            String fieldValue = cleanFields.get(fieldName);
            if (fieldValue != null && !fieldValue.trim().isEmpty()) {
                String encodedKey = URLEncoder.encode(fieldName, StandardCharsets.UTF_8);
                String encodedValue = URLEncoder.encode(fieldValue, StandardCharsets.UTF_8);
                hashData.append(encodedKey).append('=').append(encodedValue).append('&');
            }
        }

        if (hashData.length() > 0) {
            hashData.setLength(hashData.length() - 1);
        }

        // 3. Tính toán lại mã băm và so khớp (không phân biệt hoa thường)
        String calculatedHash = hmacSHA512(secretKey, hashData.toString());
        return calculatedHash.equalsIgnoreCase(secureHash);
    }

    /**
     * Lấy địa chỉ IP IPv4 chuẩn xác của Client (chuẩn hóa IPv6 localhost về 127.0.0.1)
     */
    public static String getIpAddress(HttpServletRequest request) {
        String ipAddress = request.getHeader("X-Forwarded-For");
        if (ipAddress == null || ipAddress.isEmpty() || "unknown".equalsIgnoreCase(ipAddress)) {
            ipAddress = request.getHeader("Proxy-Client-IP");
        }
        if (ipAddress == null || ipAddress.isEmpty() || "unknown".equalsIgnoreCase(ipAddress)) {
            ipAddress = request.getHeader("WL-Proxy-Client-IP");
        }
        if (ipAddress == null || ipAddress.isEmpty() || "unknown".equalsIgnoreCase(ipAddress)) {
            ipAddress = request.getRemoteAddr();
        }

        // VNPAY bắt buộc địa chỉ IPv4, nếu là IPv6 localhost thì chuẩn hóa về 127.0.0.1
        if ("0:0:0:0:0:0:0:1".equals(ipAddress) || "::1".equals(ipAddress)) {
            ipAddress = "127.0.0.1";
        }
        // Trường hợp qua nhiều tầng Proxy, lấy địa chỉ IP gốc đầu tiên
        if (ipAddress != null && ipAddress.contains(",")) {
            ipAddress = ipAddress.split(",")[0].trim();
        }
        return ipAddress;
    }
}