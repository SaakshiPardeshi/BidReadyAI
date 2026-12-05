package com.bidready.ai.auth.web;

import com.bidready.ai.auth.service.UserAdminService;
import com.bidready.ai.auth.web.AuthDtos.CreateUserRequest;
import com.bidready.ai.auth.web.AuthDtos.OrganizationDto;
import com.bidready.ai.auth.web.AuthDtos.UserSummaryDto;
import com.bidready.ai.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Admin-only REST controller for managing users and organizations.
 */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('SYSTEM_ADMIN')")
public class UserAdminController {

    private final UserAdminService userAdminService;

    public UserAdminController(UserAdminService userAdminService) {
        this.userAdminService = userAdminService;
    }

    @GetMapping("/users")
    public ApiResponse<Page<UserSummaryDto>> listUsers(
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20) Pageable pageable) {
        return ApiResponse.ok(userAdminService.searchUsers(search, pageable));
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<UserSummaryDto> createUser(@Valid @RequestBody CreateUserRequest request) {
        return ApiResponse.created(userAdminService.createUser(request), "User created");
    }

    @PatchMapping("/users/{userId}/status")
    public ApiResponse<UserSummaryDto> updateStatus(@PathVariable UUID userId, @RequestParam boolean active) {
        return ApiResponse.ok(userAdminService.setUserActiveStatus(userId, active));
    }

    @GetMapping("/organizations")
    public ApiResponse<List<OrganizationDto>> listOrganizations() {
        return ApiResponse.ok(userAdminService.listOrganizations());
    }
}
