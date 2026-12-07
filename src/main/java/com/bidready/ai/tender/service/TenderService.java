package com.bidready.ai.tender.service;

import com.bidready.ai.audit.service.AuditEventService;
import com.bidready.ai.auth.domain.Organization;
import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.OrganizationRepository;
import com.bidready.ai.auth.repository.UserRepository;
import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.common.BusinessConflictException;
import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.tender.domain.ExtractionSource;
import com.bidready.ai.tender.domain.ProcurementCategory;
import com.bidready.ai.tender.domain.RequirementReviewStatus;
import com.bidready.ai.tender.domain.Tender;
import com.bidready.ai.tender.domain.TenderRequirement;
import com.bidready.ai.tender.domain.TenderStatus;
import com.bidready.ai.tender.domain.TenderVersion;
import com.bidready.ai.tender.repository.TenderRepository;
import com.bidready.ai.tender.repository.TenderRequirementRepository;
import com.bidready.ai.tender.repository.TenderVersionRepository;
import com.bidready.ai.tender.web.TenderDtos.AddManualRequirementRequest;
import com.bidready.ai.tender.web.TenderDtos.CreateTenderRequest;
import com.bidready.ai.tender.web.TenderDtos.CreateVersionRequest;
import com.bidready.ai.tender.web.TenderDtos.RequirementDto;
import com.bidready.ai.tender.web.TenderDtos.TenderDetailDto;
import com.bidready.ai.tender.web.TenderDtos.TenderSummaryDto;
import com.bidready.ai.tender.web.TenderDtos.TenderVersionDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Manages Tender creation, corrigendum versioning, publication, and manual requirements.
 */
@Service
public class TenderService {

    private static final List<TenderStatus> BIDDER_VISIBLE_STATUSES = List.of(TenderStatus.PUBLISHED, TenderStatus.CLOSED);

    private final TenderRepository tenderRepository;
    private final TenderVersionRepository versionRepository;
    private final TenderRequirementRepository requirementRepository;
    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final AccessGuardService accessGuard;
    private final AuditEventService auditEventService;

    public TenderService(
            TenderRepository tenderRepository,
            TenderVersionRepository versionRepository,
            TenderRequirementRepository requirementRepository,
            OrganizationRepository organizationRepository,
            UserRepository userRepository,
            AccessGuardService accessGuard,
            AuditEventService auditEventService) {
        this.tenderRepository = tenderRepository;
        this.versionRepository = versionRepository;
        this.requirementRepository = requirementRepository;
        this.organizationRepository = organizationRepository;
        this.userRepository = userRepository;
        this.accessGuard = accessGuard;
        this.auditEventService = auditEventService;
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public Page<TenderSummaryDto> searchTenders(String search, ProcurementCategory category, Pageable pageable) {
        BidReadyUserPrincipal principal = accessGuard.requireCurrentPrincipal();
        List<TenderStatus> allowedStatuses = accessGuard.isPrivilegedEvaluatorOrAdmin(principal)
                ? null
                : BIDDER_VISIBLE_STATUSES;
        return tenderRepository.searchTenders(search, category, allowedStatuses, pageable)
                .map(this::toSummary);
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public TenderDetailDto getTenderDetail(UUID tenderId) {
        Tender tender = tenderRepository.findWithOrgById(tenderId)
                .orElseThrow(() -> new ResourceNotFoundException("Tender not found: " + tenderId));
        BidReadyUserPrincipal principal = accessGuard.requireCurrentPrincipal();
        if (!accessGuard.isPrivilegedEvaluatorOrAdmin(principal) && !BIDDER_VISIBLE_STATUSES.contains(tender.getStatus())) {
            throw new AccessDeniedException("Draft tenders are not visible to bidders.");
        }
        List<TenderVersionDto> versions = versionRepository.findByTenderIdOrderByVersionNumberDesc(tenderId).stream()
                .map(this::toVersionDto)
                .toList();
        return new TenderDetailDto(
                tender.getId(),
                tender.getProcuringOrg().getId(),
                tender.getProcuringOrg().getName(),
                tender.getTenderReferenceNo(),
                tender.getTitle(),
                tender.getDepartmentName(),
                tender.getProcurementCategory(),
                tender.getEstimatedValueInr(),
                tender.getStatus(),
                tender.getCreatedAt(),
                versions
        );
    }

    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','SYSTEM_ADMIN')")
    @Transactional
    public TenderDetailDto createTender(CreateTenderRequest req) {
        if (tenderRepository.existsByTenderReferenceNoIgnoreCase(req.tenderReferenceNo().trim())) {
            throw new BusinessConflictException("Tender reference '" + req.tenderReferenceNo() + "' already exists.");
        }
        BidReadyUserPrincipal principal = accessGuard.requireCurrentPrincipal();
        Organization org = organizationRepository.findById(principal.getOrganizationId())
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found."));
        User user = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        Tender tender = tenderRepository.save(new Tender(
                org,
                req.tenderReferenceNo(),
                req.title(),
                req.departmentName(),
                req.procurementCategory(),
                req.estimatedValueInr(),
                user));

        versionRepository.save(new TenderVersion(
                tender,
                1,
                req.submissionDeadline(),
                req.mseExemptionAllowed(),
                req.startupExemptionAllowed(),
                req.miiPreferenceApplicable(),
                "Initial tender release (v1)",
                user));

        auditEventService.record("TENDER_CREATED", "Tender", tender.getId(), null,
                null, Map.of("tenderReferenceNo", tender.getTenderReferenceNo(), "title", tender.getTitle()),
                "Tender initialized at v1", null, null);
        return getTenderDetail(tender.getId());
    }

    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','SYSTEM_ADMIN')")
    @Transactional
    public TenderVersionDto createCorrigendumVersion(UUID tenderId, CreateVersionRequest req) {
        Tender tender = tenderRepository.findWithOrgById(tenderId)
                .orElseThrow(() -> new ResourceNotFoundException("Tender not found: " + tenderId));
        BidReadyUserPrincipal principal = accessGuard.requireCurrentPrincipal();
        User user = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        List<TenderVersion> existing = versionRepository.findByTenderIdOrderByVersionNumberDesc(tenderId);
        int nextVersion = existing.isEmpty() ? 1 : existing.getFirst().getVersionNumber() + 1;
        for (TenderVersion tv : existing) {
            if (tv.isActive()) {
                tv.setActive(false);
                versionRepository.save(tv);
            }
        }

        TenderVersion created = versionRepository.save(new TenderVersion(
                tender,
                nextVersion,
                req.submissionDeadline(),
                req.mseExemptionAllowed(),
                req.startupExemptionAllowed(),
                req.miiPreferenceApplicable(),
                req.changeSummary(),
                user));
        auditEventService.record("TENDER_VERSION_CREATED", "TenderVersion", created.getId(), null,
                null, Map.of("tenderId", tenderId.toString(), "versionNumber", nextVersion),
                req.changeSummary(), null, null);
        return toVersionDto(created);
    }

    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','SYSTEM_ADMIN')")
    @Transactional
    public TenderSummaryDto publishTender(UUID tenderId) {
        Tender tender = tenderRepository.findWithOrgById(tenderId)
                .orElseThrow(() -> new ResourceNotFoundException("Tender not found: " + tenderId));
        tender.setStatus(TenderStatus.PUBLISHED);
        return toSummary(tenderRepository.save(tender));
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public List<RequirementDto> getActiveRequirements(UUID tenderId) {
        getTenderDetail(tenderId); // enforces visibility check
        TenderVersion active = versionRepository.findByTenderIdAndActiveTrue(tenderId)
                .orElseThrow(() -> new ResourceNotFoundException("No active version found for tender: " + tenderId));
        return requirementRepository.findByTenderVersionIdOrderByRequirementCodeAsc(active.getId()).stream()
                .map(this::toRequirementDto)
                .toList();
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public List<RequirementDto> getRequirementsByVersion(UUID versionId) {
        TenderVersion tv = versionRepository.findById(versionId)
                .orElseThrow(() -> new ResourceNotFoundException("Tender version not found: " + versionId));
        getTenderDetail(tv.getTender().getId());
        return requirementRepository.findByTenderVersionIdOrderByRequirementCodeAsc(versionId).stream()
                .map(this::toRequirementDto)
                .toList();
    }

    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','SYSTEM_ADMIN')")
    @Transactional
    public RequirementDto addManualRequirement(UUID versionId, AddManualRequirementRequest req) {
        TenderVersion tv = versionRepository.findById(versionId)
                .orElseThrow(() -> new ResourceNotFoundException("Tender version not found: " + versionId));
        if (requirementRepository.existsByTenderVersionIdAndRequirementCodeIgnoreCase(versionId, req.requirementCode().trim())) {
            throw new BusinessConflictException("Requirement code '" + req.requirementCode() + "' already exists in this version.");
        }
        BidReadyUserPrincipal principal = accessGuard.requireCurrentPrincipal();
        User reviewer = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        TenderRequirement requirement = new TenderRequirement(
                tv,
                req.requirementCode(),
                req.title(),
                req.description(),
                req.originalClause(),
                req.clauseReference(),
                req.pageNumber(),
                req.category(),
                req.criticality(),
                req.ruleCode(),
                req.thresholdNumeric(),
                req.thresholdUnit(),
                req.requiredDocType(),
                ExtractionSource.MANUAL_ADDED,
                BigDecimal.ONE,
                RequirementReviewStatus.APPROVED);
        requirement.setReviewedBy(reviewer);
        requirement.setReviewedAt(Instant.now());
        requirement.setReviewComment("Manually added by officer");
        return toRequirementDto(requirementRepository.save(requirement));
    }

    private TenderSummaryDto toSummary(Tender t) {
        return new TenderSummaryDto(
                t.getId(),
                t.getProcuringOrg().getId(),
                t.getProcuringOrg().getName(),
                t.getTenderReferenceNo(),
                t.getTitle(),
                t.getDepartmentName(),
                t.getProcurementCategory(),
                t.getEstimatedValueInr(),
                t.getStatus(),
                t.getCreatedAt()
        );
    }

    private TenderVersionDto toVersionDto(TenderVersion v) {
        return new TenderVersionDto(
                v.getId(),
                v.getVersionNumber(),
                v.getSubmissionDeadline(),
                v.isMseExemptionAllowed(),
                v.isStartupExemptionAllowed(),
                v.isMiiPreferenceApplicable(),
                v.getChangeSummary(),
                v.isActive(),
                v.getCreatedAt()
        );
    }

    private RequirementDto toRequirementDto(TenderRequirement r) {
        return new RequirementDto(
                r.getId(),
                r.getTenderVersion().getId(),
                r.getRequirementCode(),
                r.getTitle(),
                r.getDescription(),
                r.getOriginalClause(),
                r.getClauseReference(),
                r.getPageNumber(),
                r.getCategory(),
                r.getCriticality(),
                r.getRuleCode(),
                r.getThresholdNumeric(),
                r.getThresholdUnit(),
                r.getRequiredDocType(),
                r.getExtractionSource(),
                r.getExtractionConfidence(),
                r.getReviewStatus()
        );
    }
}
