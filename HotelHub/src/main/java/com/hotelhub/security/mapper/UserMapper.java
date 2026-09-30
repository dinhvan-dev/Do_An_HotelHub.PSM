package com.hotelhub.security.mapper;

import com.hotelhub.security.domain.User;
import com.hotelhub.security.dto.response.UserResponse;
import org.mapstruct.Mapper;

import java.util.List;

/**
 * Mapper chuyển đổi giữa Entity User và DTO UserResponse.
 * MapStruct tự động sinh code lúc biên dịch (Compile-time), hiệu năng tương đương code tay.
 */
@Mapper(componentModel = "spring")
public interface UserMapper {

    /**
     * Chuyển đổi 1 User Entity sang UserResponse DTO
     */
    UserResponse toResponse(User user);

    /**
     * Chuyển đổi danh sách User Entity sang danh sách UserResponse DTO
     */
    List<UserResponse> toResponseList(List<User> users);
}