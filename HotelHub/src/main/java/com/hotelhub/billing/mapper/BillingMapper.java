package com.hotelhub.billing.mapper;

import com.hotelhub.billing.domain.BookingCharge;
import com.hotelhub.billing.domain.Payment;
import com.hotelhub.billing.dto.response.ChargeResponse;
import com.hotelhub.billing.dto.response.PaymentResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface BillingMapper {

    @Mapping(source = "bookingChargeId", target = "bookingChargeId")
    @Mapping(source = "bookingChargeId", target = "id")
    ChargeResponse toChargeResponse(BookingCharge charge);

    @Mapping(source = "paymentId", target = "paymentId")
    @Mapping(source = "paymentId", target = "id")
    PaymentResponse toPaymentResponse(Payment payment);
}
