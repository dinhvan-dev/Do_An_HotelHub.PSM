package com.hotelhub.property.controller;

import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.property.repository.RoomReviewRepository;
import com.hotelhub.property.service.RoomExperienceService;
import com.hotelhub.security.domain.CustomUserDetails;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class RoomExperienceController {
    private final RoomExperienceService service;

    @GetMapping("/room-types/ratings")
    public ApiResponse<List<RoomReviewRepository.Summary>> ratings() {
        return ApiResponse.success(service.ratings());
    }

    @GetMapping("/room-types/{id}/reviews")
    public ApiResponse<RoomExperienceService.ReviewPage> reviews(@PathVariable String id,
                                                               @RequestParam(defaultValue = "0") int page) {
        return ApiResponse.success(service.list(id, page));
    }

    @GetMapping("/my/rooms")
    @PreAuthorize("hasRole('GUEST')")
    public ApiResponse<RoomExperienceService.MyRooms> mine(@AuthenticationPrincipal CustomUserDetails user) {
        return ApiResponse.success(service.mine(user.getId()));
    }

    @PutMapping("/my/rooms/{id}/favorite")
    @PreAuthorize("hasRole('GUEST')")
    public ApiResponse<Void> save(@AuthenticationPrincipal CustomUserDetails user, @PathVariable String id) {
        service.favorite(user.getId(), id, true);
        return ApiResponse.ok();
    }

    @DeleteMapping("/my/rooms/{id}/favorite")
    @PreAuthorize("hasRole('GUEST')")
    public ApiResponse<Void> unsave(@AuthenticationPrincipal CustomUserDetails user, @PathVariable String id) {
        service.favorite(user.getId(), id, false);
        return ApiResponse.ok();
    }

    @PutMapping("/my/rooms/{id}/review")
    @PreAuthorize("hasRole('GUEST')")
    public ApiResponse<Void> review(@AuthenticationPrincipal CustomUserDetails user, @PathVariable String id,
                                    @Valid @RequestBody RoomExperienceService.ReviewInput input) {
        service.review(user.getId(), id, input);
        return ApiResponse.ok();
    }

    @DeleteMapping("/my/rooms/{id}/review")
    @PreAuthorize("hasRole('GUEST')")
    public ApiResponse<Void> remove(@AuthenticationPrincipal CustomUserDetails user, @PathVariable String id) {
        service.removeReview(user.getId(), id);
        return ApiResponse.ok();
    }
}
