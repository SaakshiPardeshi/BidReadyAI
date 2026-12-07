package com.bidready.ai.bidder.service;

import com.bidready.ai.auth.domain.Organization;
import com.bidready.ai.auth.domain.OrganizationType;
import com.bidready.ai.auth.repository.OrganizationRepository;
import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.bidder.domain.Bidder;
import com.bidready.ai.bidder.domain.BidderFinancial;
import com.bidready.ai.bidder.domain.BidderProfile;
import com.bidready.ai.bidder.domain.BidderRegistration;
import com.bidready.ai.bidder.repository.BidderFinancialRepository;
import com.bidready.ai.bidder.repository.BidderProfileRepository;
import com.bidready.ai.bidder.repository.BidderRegistrationRepository;
import com.bidready.ai.bidder.repository.BidderRepository;
import com.bidready.ai.bidder.web.BidderDtos.AddFinancialYearRequest;
import com.bidready.ai.bidder.web.BidderDtos.AddRegistrationRequest;
import com.bidready.ai.bidder.web.BidderDtos.BidderDigitalTwinDto;
import com.bidready.ai.bidder.web.BidderDtos.BidderSummaryDto;
import com.bidready.ai.bidder.web.BidderDtos.CreateBidderRequest;
import com.bidready.ai.bidder.web.BidderDtos.FinancialYearDto;
import com.bidready.ai.bidder.web.BidderDtos.RegistrationDto;
import com.bidready.ai.bidder.web.BidderDtos.UpdateDigitalTwinRequest;
import com.bidready.ai.common.BusinessConflictException;
import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.common.VerificationLabel;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Manages Bidder records and their reusable Compliance Digital Twin profiles.
 * Enforces strict backend tenant isolation via AccessGuardService.
 */
@Service
public class BidderDigitalTwinService {

    private final BidderRepository bidderRepository;
    private final BidderProfileRepository profileRepository;
    private final BidderRegistrationRepository registrationRepository;
    private final BidderFinancialRepository financialRepository;
    private final OrganizationRepository organizationRepository;
    private final AccessGuardService accessGuard;

    public BidderDigitalTwinService(
            BidderRepository bidderRepository,
            BidderProfileRepository profileRepository,
            BidderRegistrationRepository registrationRepository,
            BidderFinancialRepository financialRepository,
            OrganizationRepository organizationRepository,
            AccessGuardService accessGuard) {
        this.bidderRepository = bidderRepository;
        this.profileRepository = profileRepository;
        this.registrationRepository = registrationRepository;
        this.financialRepository = financialRepository;
        this.organizationRepository = organizationRepository;
        this.accessGuard = accessGuard;
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public Page<BidderSummaryDto> listBidders(String search, Pageable pageable) {
        BidReadyUserPrincipal principal = accessGuard.requireCurrentPrincipal();
        if (!accessGuard.isPrivilegedEvaluatorOrAdmin(principal)) {
            return bidderRepository.findByOrganizationId(principal.getOrganizationId())
                    .map(b -> (Page<BidderSummaryDto>) new PageImpl<>(List.of(toSummary(b)), pageable, 1))
                    .orElseGet(() -> new PageImpl<>(List.of(), pageable, 0));
        }
        return bidderRepository.searchBidders(search, pageable).map(this::toSummary);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','BIDDER')")
    @Transactional
    public BidderDigitalTwinDto createBidder(CreateBidderRequest req) {
        accessGuard.assertCanModifyBidderOrganization(req.organizationId());
        if (bidderRepository.findByOrganizationId(req.organizationId()).isPresent()) {
            throw new BusinessConflictException("A bidder profile already exists for this organization.");
        }
        Organization org = organizationRepository.findById(req.organizationId())
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found: " + req.organizationId()));
        if (org.getOrgType() != OrganizationType.BIDDER_ORG) {
            throw new BusinessConflictException("Organization must have type BIDDER_ORG to register as a bidder.");
        }
        Bidder bidder = bidderRepository.save(new Bidder(org, req.legalName(), req.tradeName(), req.bidderType()));
        BidderProfile profile = profileRepository.save(new BidderProfile(bidder));
        return toDigitalTwin(bidder, profile);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public BidderDigitalTwinDto getDigitalTwin(UUID bidderId) {
        Bidder bidder = bidderRepository.findWithOrgById(bidderId)
                .orElseThrow(() -> new ResourceNotFoundException("Bidder not found: " + bidderId));
        accessGuard.assertCanAccessOrganization(bidder.getOrganization().getId());
        BidderProfile profile = profileRepository.findByBidderId(bidderId)
                .orElseThrow(() -> new ResourceNotFoundException("Bidder profile not found for bidder: " + bidderId));
        return toDigitalTwin(bidder, profile);
    }

    @PreAuthorize("hasRole('BIDDER')")
    @Transactional(readOnly = true)
    public BidderDigitalTwinDto getMyDigitalTwin() {
        BidReadyUserPrincipal principal = accessGuard.requireCurrentPrincipal();
        Bidder bidder = bidderRepository.findByOrganizationId(principal.getOrganizationId())
                .orElseThrow(() -> new ResourceNotFoundException("No bidder Digital Twin registered for your organization."));
        BidderProfile profile = profileRepository.findByBidderId(bidder.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Bidder profile missing."));
        return toDigitalTwin(bidder, profile);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','BIDDER')")
    @Transactional
    public BidderDigitalTwinDto updateDigitalTwin(UUID bidderId, UpdateDigitalTwinRequest req) {
        Bidder bidder = bidderRepository.findWithOrgById(bidderId)
                .orElseThrow(() -> new ResourceNotFoundException("Bidder not found: " + bidderId));
        accessGuard.assertCanModifyBidderOrganization(bidder.getOrganization().getId());

        BidderProfile profile = profileRepository.findByBidderId(bidderId)
                .orElseThrow(() -> new ResourceNotFoundException("Bidder profile missing."));

        String panNorm = normalizeUpperOrNull(req.pan());
        if (panNorm != null && profileRepository.existsByPanNormalizedAndBidderIdNot(panNorm, bidderId)) {
            throw new BusinessConflictException("Another bidder profile already uses PAN: " + panNorm);
        }

        profile.setPanNormalized(panNorm);
        profile.setGstinNormalized(normalizeUpperOrNull(req.gstin()));
        profile.setUdyamNumber(normalizeUpperOrNull(req.udyamNumber()));
        profile.setCinNumber(normalizeUpperOrNull(req.cinNumber()));
        profile.setDpiitNumber(normalizeUpperOrNull(req.dpiitNumber()));
        profile.setRegisteredAddress(req.registeredAddress());
        profile.setStateCode(normalizeUpperOrNull(req.stateCode()));
        profile.setMse(req.isMse());
        profile.setStartup(req.isStartup());
        profile.setMiiLocalVendor(req.isMiiLocalVendor());
        profile.setLocalContentPct(req.localContentPct());
        profile.setYearsInOperation(req.yearsInOperation());
        profile.setDebarmentDeclared(req.debarmentDeclared());

        return toDigitalTwin(bidder, profileRepository.save(profile));
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','BIDDER')")
    @Transactional
    public RegistrationDto addRegistration(UUID bidderId, AddRegistrationRequest req) {
        Bidder bidder = bidderRepository.findWithOrgById(bidderId)
                .orElseThrow(() -> new ResourceNotFoundException("Bidder not found: " + bidderId));
        accessGuard.assertCanModifyBidderOrganization(bidder.getOrganization().getId());
        BidderProfile profile = profileRepository.findByBidderId(bidderId)
                .orElseThrow(() -> new ResourceNotFoundException("Bidder profile missing."));

        if (req.issueDate() != null && req.expiryDate() != null && req.expiryDate().isBefore(req.issueDate())) {
            throw new BusinessConflictException("Expiry date cannot be earlier than issue date.");
        }

        BidderRegistration reg = registrationRepository.save(new BidderRegistration(
                profile,
                req.registrationType(),
                req.registrationNum(),
                req.issuingAuthority(),
                req.issueDate(),
                req.expiryDate(),
                VerificationLabel.MANUAL_VERIFICATION));
        return toRegistrationDto(reg);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','BIDDER')")
    @Transactional
    public FinancialYearDto addFinancialYear(UUID bidderId, AddFinancialYearRequest req) {
        Bidder bidder = bidderRepository.findWithOrgById(bidderId)
                .orElseThrow(() -> new ResourceNotFoundException("Bidder not found: " + bidderId));
        accessGuard.assertCanModifyBidderOrganization(bidder.getOrganization().getId());
        BidderProfile profile = profileRepository.findByBidderId(bidderId)
                .orElseThrow(() -> new ResourceNotFoundException("Bidder profile missing."));

        if (financialRepository.existsByBidderProfileIdAndFinancialYear(profile.getId(), req.financialYear().trim())) {
            throw new BusinessConflictException("Financial year '" + req.financialYear() + "' is already recorded.");
        }

        BidderFinancial fin = financialRepository.save(new BidderFinancial(
                profile,
                req.financialYear(),
                req.annualTurnoverInr(),
                req.netWorthInr(),
                req.audited(),
                req.caCertified()));
        return toFinancialDto(fin);
    }

    private String normalizeUpperOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private BidderSummaryDto toSummary(Bidder b) {
        BidderProfile p = profileRepository.findByBidderId(b.getId()).orElse(null);
        return new BidderSummaryDto(
                b.getId(),
                b.getOrganization().getId(),
                b.getOrganization().getName(),
                b.getLegalName(),
                b.getTradeName(),
                b.getBidderType(),
                b.getStatus(),
                p != null ? p.getPanNormalized() : null,
                p != null ? p.getGstinNormalized() : null,
                p != null && p.isMse(),
                p != null && p.isStartup(),
                b.getCreatedAt()
        );
    }

    private BidderDigitalTwinDto toDigitalTwin(Bidder b, BidderProfile p) {
        List<RegistrationDto> regs = registrationRepository
                .findByBidderProfileIdOrderByExpiryDateAsc(p.getId()).stream()
                .map(this::toRegistrationDto)
                .toList();
        List<FinancialYearDto> fins = financialRepository
                .findByBidderProfileIdOrderByFinancialYearDesc(p.getId()).stream()
                .map(this::toFinancialDto)
                .toList();
        return new BidderDigitalTwinDto(
                b.getId(),
                b.getOrganization().getId(),
                b.getOrganization().getName(),
                b.getLegalName(),
                b.getTradeName(),
                b.getBidderType(),
                b.getStatus(),
                p.getPanNormalized(),
                p.getGstinNormalized(),
                p.getUdyamNumber(),
                p.getCinNumber(),
                p.getDpiitNumber(),
                p.getRegisteredAddress(),
                p.getStateCode(),
                p.isMse(),
                p.isStartup(),
                p.isMiiLocalVendor(),
                p.getLocalContentPct(),
                p.getYearsInOperation(),
                p.isDebarmentDeclared(),
                p.getUpdatedAt(),
                regs,
                fins
        );
    }

    private RegistrationDto toRegistrationDto(BidderRegistration r) {
        return new RegistrationDto(
                r.getId(), r.getRegistrationType(), r.getRegistrationNum(), r.getIssuingAuthority(),
                r.getIssueDate(), r.getExpiryDate(), r.getVerificationLabel(), r.getCreatedAt());
    }

    private FinancialYearDto toFinancialDto(BidderFinancial f) {
        return new FinancialYearDto(
                f.getId(), f.getFinancialYear(), f.getAnnualTurnoverInr(), f.getNetWorthInr(),
                f.isAudited(), f.isCaCertified(), f.getCreatedAt());
    }
}
