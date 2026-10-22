package com.hotelhub.security.dto.request;

import java.util.Set;

import com.hotelhub.security.domain.Role;

import lombok.*;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class UpdateUserRoleRequest {
    private Set<Role> roles;
}
