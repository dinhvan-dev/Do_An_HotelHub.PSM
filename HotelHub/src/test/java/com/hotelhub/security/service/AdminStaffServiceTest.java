package com.hotelhub.security.service;

import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.User;
import com.hotelhub.security.domain.UserStatus;
import com.hotelhub.security.dto.request.UpdateProfileRequest;
import com.hotelhub.security.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AdminStaffServiceTest {
    private final UserRepository repository = mock(UserRepository.class);
    private final UserServiceImpl service = new UserServiceImpl(repository, mock(PasswordEncoder.class));

    @Test
    void staffSearchIncludesLockedAccountsWithoutIncludingGuestOnlyAccounts() {
        var pageable = PageRequest.of(0, 50);
        when(repository.searchStaff(anySet(), eq(Role.HOUSEKEEPER), eq(UserStatus.LOCKED), eq(pageable)))
                .thenReturn(Page.empty(pageable));
        service.searchStaff(Role.HOUSEKEEPER, UserStatus.LOCKED, pageable);
        verify(repository).searchStaff(eq(Set.of(Role.ADMIN, Role.MANAGER, Role.RECEPTIONIST,
                Role.HOUSEKEEPER, Role.ACCOUNTANT)), eq(Role.HOUSEKEEPER), eq(UserStatus.LOCKED), eq(pageable));
    }

    @Test
    void profileEditDoesNotChangeCredentialsOrRoles() {
        User user = new User();
        user.setUsername("reception");
        user.setEmail("reception@example.test");
        user.setPassword("existing-hash");
        user.setRoles(Set.of(Role.RECEPTIONIST));
        when(repository.findByUsernameAndDeletedFalse("reception")).thenReturn(Optional.of(user));
        when(repository.save(user)).thenReturn(user);
        UpdateProfileRequest request = new UpdateProfileRequest();
        request.setFullName("Updated Staff");
        request.setPhoneNumber("0901234567");
        service.updateProfile("reception", request);
        assertEquals("Updated Staff", user.getFullName());
        assertEquals("0901234567", user.getPhoneNumber());
        assertEquals("existing-hash", user.getPassword());
        assertEquals("reception@example.test", user.getEmail());
        assertEquals(Set.of(Role.RECEPTIONIST), user.getRoles());
    }

    @Test
    void deletedOrUnknownAccountCannotBeEdited() {
        when(repository.findByUsernameAndDeletedFalse("missing")).thenReturn(Optional.empty());
        assertThrows(BusinessException.class, () -> service.updateProfile("missing", new UpdateProfileRequest()));
        verify(repository, never()).save(any());
    }
}
