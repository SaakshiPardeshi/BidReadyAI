package com.bidready.ai.bidder.web;

import com.bidready.ai.bidder.domain.BidderStatus;
import com.bidready.ai.bidder.domain.BidderType;
import com.bidready.ai.common.VerificationLabel;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class BidderDtos {

    private BidderDtos() {
    }

    public record CreateBidderRequest(
            @NotNull(message = "Organization ID is required") UUID organizationId,
            @NotBlank(message = "Legal name is required") @Size(max = 255) String legalName,
            @Size(max = 255) String tradeName,
            @NotNull(message = "Bidder type is required") BidderType bidderType
    ) {
    }

    public record UpdateDigitalTwinRequest(
            @Pattern(regexp = "^$|^[A-Za-z]{5}[0-9]{4}[A-Za-z]$", message = "PAN must follow 10-char format (e.g. ABCDE1234F)")
            String pan,
            @Pattern(regexp = "^$|^[0-9]{2}[A-Za-z]{5}[0-9]{4}[A-Za-z][1-9A-Za-z][Zz][0-9A-Za-z]$", message = "GSTIN must be a valid 15-character format")
            String gstin,
            @Size(max = 30) String udyamNumber,
            @Size(max = 25) String cinNumber,
            @Size(max = 50) String dpiitNumber,
            String registeredAddress,
            @Size(max = 10) String stateCode,
            Boolean isMse,
            Boolean isStartup,
            Boolean isMiiLocalVendor,
            @DecimalMin("0.00") @DecimalMax("100.00") BigDecimal localContentPct,
            @Min(0) Integer yearsInOperation,
            Boolean debarmentDeclared
    ) {
        public UpdateDigitalTwinRequest {
            isMse = Boolean.TRUE.equals(isMse);
            isStartup = Boolean.TRUE.equals(isStartup);
            isMiiLocalVendor = Boolean.TRUE.equals(isMiiLocalVendor);
            debarmentDeclared = Boolean.TRUE.equals(debarmentDeclared);
        }
    }

    public record AddRegistrationRequest(
            @NotBlank(message = "Registration type is required") @Size(max = 50) String registrationType,
            @NotBlank(message = "Registration number is required") @Size(max = 100) String registrationNum,
            @Size(max = 150) String issuingAuthority,
            LocalDate issueDate,
            LocalDate expiryDate
    ) {
    }

    public record AddFinancialYearRequest(
            @NotBlank(message = "Financial year is required")
            @Pattern(regexp = "^[0-9]{4}-[0-9]{4}$", message = "Financial year must match YYYY-YYYY (e.g. 2024-2025)")
            String financialYear,
            @NotNull @DecimalMin(value = "0.00", message = "Turnover cannot be negative")
            BigDecimal annualTurnoverInr,
            BigDecimal netWorthInr,
            Boolean audited,
            Boolean caCertified
    ) {
        public AddFinancialYearRequest {
            audited = Boolean.TRUE.equals(audited);
            caCertified = Boolean.TRUE.equals(caCertified);
        }
    }

    public record RegistrationDto(
            UUID id,
            String registrationType,
            String registrationNum,
            String issuingAuthority,
            LocalDate issueDate,
            LocalDate expiryDate,
            VerificationLabel verificationLabel,
            Instant createdAt
    ) {
    }

    public record FinancialYearDto(
            UUID id,
            String financialYear,
            BigDecimal annualTurnoverInr,
            BigDecimal netWorthInr,
            boolean audited,
            boolean caCertified,
            Instant createdAt
    ) {
    }

    public record BidderSummaryDto(
            UUID id,
            UUID organizationId,
            String organizationName,
            String legalName,
            String tradeName,
            BidderType bidderType,
            BidderStatus status,
            String panNormalized,
            String gstinNormalized,
            boolean isMse,
            boolean isStartup,
            Instant createdAt
    ) {
    }

    public record BidderDigitalTwinDto(
            UUID bidderId,
            UUID organizationId,
            String organizationName,
            String legalName,
            String tradeName,
            BidderType bidderType,
            BidderStatus status,
            String panNormalized,
            String gstinNormalized,
            String udyamNumber,
            String cinNumber,
            String dpiitNumber,
            String registeredAddress,
            String stateCode,
            boolean isMse,
            boolean isStartup,
            boolean isMiiLocalVendor,
            BigDecimal localContentPct,
            Integer yearsInOperation,
            boolean debarmentDeclared,
            Instant profileUpdatedAt,
            List<RegistrationDto> registrations,
            List<FinancialYearDto> financials
    ) {
    }
}
