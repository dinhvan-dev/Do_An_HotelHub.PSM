package com.hotelhub.housekeeping.dto.response;

import java.math.BigDecimal;

public record MinibarProduct(String code, String name, int parStock, BigDecimal unitPrice) {}
