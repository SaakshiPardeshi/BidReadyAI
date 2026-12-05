package com.bidready.ai.auth.web;

import com.bidready.ai.auth.domain.OrganizationType;
import com.bidready.ai.auth.domain.RoleName;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record LoginRequest(
            @NotBlank(message = "Email is required") @Email(message = "Invalid email format") String email,
            @NotBlank(message = "Password is required") String password,
            String otpCode
    ) {
        public LoginRequest(String email, String password) {
            this(email, password, null);
        }
    }

    public record MfaCodeRequest(
            @NotBlank(message = "6-digit OTP code is required")
            @Pattern(regexp = "^\\d{6}$", message = "OTP code must be 6 digits")
            String otpCode
    ) {
    }

    public record MfaSetupResponse(
            String secret,
            String otpAuthUri,
            String email
    ) {
    }

    public record RegisterRequest(
            @NotBlank(message = "Full name is required") @Size(min = 2, max = 150) String fullName,
            @NotBlank(message = "Organization name is required") @Size(min = 2, max = 255) String organizationName,
            @NotBlank(message = "Email is required") @Email(message = "Valid email required") String email,
            @NotBlank(message = "Password is required")
            @Size(min = 5, max = 128, message = "Password is not strong enough")
            @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d)(?=.*[^A-Za-z0-9\\s]).{5,128}$",
                    message = "Password is not strong enough")
            String password
    ) {
    }

    public record LoginResponse(
            String accessToken,
            String tokenType,
            UserSummaryDto user
    ) {
    }

    public record UserSummaryDto(
            UUID id,
            String email,
            String fullName,
            UUID organizationId,
            String organizationName,
            Set<RoleName> roles,
            boolean active,
            Instant createdAt
    ) {
    }

    public record CreateUserRequest(
            @NotNull(message = "Organization ID is required") UUID organizationId,
            @NotBlank(message = "Email is required") @Email(message = "Valid email required") String email,
            @NotBlank(message = "Full name is required") @Size(min = 2, max = 150) String fullName,
            @NotBlank(message = "Password is required") @Size(min = 8, max = 128, message = "Password must be at least 8 characters") String password,
            @NotEmpty(message = "At least one role is required") Set<RoleName> roles
    ) {
    }

    public record OrganizationDto(
            UUID id,
            String name,
            OrganizationType orgType,
            String registrationNumber,
            boolean active
    ) {
    }
}
