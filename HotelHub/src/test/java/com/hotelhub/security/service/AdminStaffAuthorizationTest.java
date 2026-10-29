package com.hotelhub.security.service;

import com.hotelhub.security.controller.UserController;
import com.hotelhub.billing.controller.BillingController;
import com.hotelhub.billing.service.BillingService;
import com.hotelhub.security.mapper.UserMapper;
import com.hotelhub.security.dto.request.UpdateProfileRequest;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class AdminStaffAuthorizationTest {
    @Configuration
    @EnableMethodSecurity
    static class Config {
        @Bean UserService service() { return mock(UserService.class); }
        @Bean UserMapper mapper() { return mock(UserMapper.class); }
        @Bean BillingService billingService() { return mock(BillingService.class); }
        @Bean BillingController billingController(BillingService service) { return new BillingController(service); }
        @Bean UserController controller(UserService service, UserMapper mapper) {
            return new UserController(service, mapper);
        }
    }

    @Test
    void nonAdminRolesCannotListAllStaffOrEditOtherProfiles() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var controller = context.getBean(UserController.class);
            for (String role : List.of("GUEST", "MANAGER", "RECEPTIONIST", "HOUSEKEEPER", "ACCOUNTANT")) {
                SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                        "tester", null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
                assertThrows(AccessDeniedException.class, () -> controller.searchStaff(null, null, PageRequest.of(0, 50)));
                assertThrows(AccessDeniedException.class, () -> controller.updateStaffProfile("employee", new UpdateProfileRequest()));
            }
            verifyNoInteractions(context.getBean(UserService.class));
        } finally { SecurityContextHolder.clearContext(); }
    }

    @Test
    void adminCanListAllStaff() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    "administrator", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
            var service = context.getBean(UserService.class);
            when(service.searchStaff(isNull(), isNull(), any())).thenReturn(Page.empty());
            var result = context.getBean(UserController.class).searchStaff(null, null, PageRequest.of(0, 50));
            assertNotNull(result);
            verify(service).searchStaff(isNull(), isNull(), any());
        } finally { SecurityContextHolder.clearContext(); }
    }

    @Test
    void accountantCanReadBillsWhileGuestAndHousekeeperCannot() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var controller = context.getBean(BillingController.class);
            for (String role : List.of("ADMIN", "MANAGER", "RECEPTIONIST", "ACCOUNTANT")) {
                SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                        "tester", null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
                assertDoesNotThrow(() -> controller.getBillSummary("TEST-BOOKING"));
            }
            for (String role : List.of("GUEST", "HOUSEKEEPER")) {
                SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                        "tester", null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
                assertThrows(AccessDeniedException.class, () -> controller.getBillSummary("TEST-BOOKING"));
                assertThrows(AccessDeniedException.class, () -> controller.processPayment(null));
            }
            verify(context.getBean(BillingService.class), times(4)).getBillSummary("TEST-BOOKING");
        } finally { SecurityContextHolder.clearContext(); }
    }
}
