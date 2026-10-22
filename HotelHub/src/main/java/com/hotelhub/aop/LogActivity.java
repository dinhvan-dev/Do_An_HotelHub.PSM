package com.hotelhub.aop;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface LogActivity {
    /**
     * Tên hành động nghiệp vụ (VD: UPDATE_ROLES, CREATE_STAFF, CANCEL_BOOKING)
     */
    String action();

    /**
     * Mô tả chi tiết hành động
     */
    String description() default "";
}