package com.hotelhub.guest.exception;

import com.hotelhub.common.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum GuestErrorCode implements ErrorCode {

    GUEST_NOT_FOUND(3001, "Guest profile not found", HttpStatus.NOT_FOUND),
    GUEST_ID_NUMBER_ALREADY_EXISTS(3002, "Guest with this identification number already exists", HttpStatus.CONFLICT),
    GUEST_IS_BLACKLISTED(3003, "Guest is currently blacklisted and cannot be booked", HttpStatus.FORBIDDEN),
    BLACKLIST_REASON_REQUIRED(3004, "Blacklist reason must be provided when blacklisting a guest", HttpStatus.BAD_REQUEST),
    CANNOT_DELETE_GUEST_WITH_ACTIVE_BOOKING(3005, "Cannot delete guest with active or upcoming bookings", HttpStatus.CONFLICT);

    private final int code;
    private final String message;
    private final HttpStatus httpStatus;
}