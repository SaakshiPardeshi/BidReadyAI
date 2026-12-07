package com.bidready.ai.tender.service;

import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.tender.domain.TenderRequirement;
import com.bidready.ai.tender.domain.TenderVersion;
import com.bidready.ai.tender.repository.TenderRequirementRepository;
import com.bidready.ai.tender.repository.TenderVersionRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Tender Change Impact Analyzer: compares two tender versions (e.g. v1 vs corrigendum v2)
 * to identify added, removed, or modified requirements, thresholds, and deadlines.
 */
@Service
public class TenderChangeImpactService {

    private final TenderVersionRepository versionRepository;
    private final TenderRequirementRepository requirementRepository;

    public TenderChangeImpactService(
            TenderVersionRepository versionRepository,
            TenderRequirementRepository requirementRepository) {
        this.versionRepository = versionRepository;
        this.requirementRepository = requirementRepository;
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public TenderDiffReport analyzeDiff(UUID tenderId, int fromVersionNum, int toVersionNum) {
        List<TenderVersion> versions = versionRepository.findByTenderIdOrderByVersionNumberDesc(tenderId);
        TenderVersion fromVer = versions.stream().filter(v -> v.getVersionNumber() == fromVersionNum).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Tender version v" + fromVersionNum + " not found."));
        TenderVersion toVer = versions.stream().filter(v -> v.getVersionNumber() == toVersionNum).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Tender version v" + toVersionNum + " not found."));

        List<String> metadataChanges = new ArrayList<>();
        if (!Objects.equals(fromVer.getSubmissionDeadline(), toVer.getSubmissionDeadline())) {
            metadataChanges.add("Submission deadline changed from " + fromVer.getSubmissionDeadline()
                    + " to " + toVer.getSubmissionDeadline());
        }
        if (fromVer.isMseExemptionAllowed() != toVer.isMseExemptionAllowed()) {
            metadataChanges.add("MSE exemption allowed changed from " + fromVer.isMseExemptionAllowed()
                    + " to " + toVer.isMseExemptionAllowed());
        }
        if (fromVer.isStartupExemptionAllowed() != toVer.isStartupExemptionAllowed()) {
            metadataChanges.add("Startup exemption changed from " + fromVer.isStartupExemptionAllowed()
                    + " to " + toVer.isStartupExemptionAllowed());
        }
        if (fromVer.isMiiPreferenceApplicable() != toVer.isMiiPreferenceApplicable()) {
            metadataChanges.add("Make in India preference changed from " + fromVer.isMiiPreferenceApplicable()
                    + " to " + toVer.isMiiPreferenceApplicable());
        }

        Map<String, TenderRequirement> fromMap = new LinkedHashMap<>();
        requirementRepository.findByTenderVersionIdOrderByRequirementCodeAsc(fromVer.getId())
                .forEach(r -> fromMap.put(r.getRequirementCode(), r));
        Map<String, TenderRequirement> toMap = new LinkedHashMap<>();
        requirementRepository.findByTenderVersionIdOrderByRequirementCodeAsc(toVer.getId())
                .forEach(r -> toMap.put(r.getRequirementCode(), r));

        List<RequirementChange> added = new ArrayList<>();
        List<RequirementChange> removed = new ArrayList<>();
        List<RequirementChange> modified = new ArrayList<>();

        for (var entry : toMap.entrySet()) {
            TenderRequirement next = entry.getValue();
            TenderRequirement prev = fromMap.get(entry.getKey());
            if (prev == null) {
                added.add(new RequirementChange(next.getRequirementCode(), next.getTitle(), "ADDED", "New requirement added in v" + toVersionNum));
            } else {
                List<String> diffs = compareReq(prev, next);
                if (!diffs.isEmpty()) {
                    modified.add(new RequirementChange(next.getRequirementCode(), next.getTitle(), "MODIFIED", String.join("; ", diffs)));
                }
            }
        }
        for (var entry : fromMap.entrySet()) {
            if (!toMap.containsKey(entry.getKey())) {
                TenderRequirement old = entry.getValue();
                removed.add(new RequirementChange(old.getRequirementCode(), old.getTitle(), "REMOVED", "Removed in v" + toVersionNum));
            }
        }

        boolean requiresReEvaluation = !metadataChanges.isEmpty() || !added.isEmpty() || !removed.isEmpty() || !modified.isEmpty();

        return new TenderDiffReport(
                tenderId, fromVersionNum, toVersionNum, toVer.getChangeSummary(),
                metadataChanges, added, removed, modified, requiresReEvaluation, Instant.now());
    }

    private List<String> compareReq(TenderRequirement a, TenderRequirement b) {
        List<String> diffs = new ArrayList<>();
        if (a.getCriticality() != b.getCriticality()) {
            diffs.add("Criticality: " + a.getCriticality() + " -> " + b.getCriticality());
        }
        boolean threshDiff = (a.getThresholdNumeric() == null && b.getThresholdNumeric() != null)
                || (a.getThresholdNumeric() != null && b.getThresholdNumeric() == null)
                || (a.getThresholdNumeric() != null && a.getThresholdNumeric().compareTo(b.getThresholdNumeric()) != 0);
        if (threshDiff) {
            diffs.add("Threshold: " + a.getThresholdNumeric() + " -> " + b.getThresholdNumeric());
        }
        if (!Objects.equals(a.getRequiredDocType(), b.getRequiredDocType())) {
            diffs.add("Required Doc: " + a.getRequiredDocType() + " -> " + b.getRequiredDocType());
        }
        if (!Objects.equals(a.getOriginalClause(), b.getOriginalClause())) {
            diffs.add("Clause text updated");
        }
        return diffs;
    }

    public record RequirementChange(String requirementCode, String title, String changeType, String details) {
    }

    public record TenderDiffReport(
            UUID tenderId,
            int fromVersion,
            int toVersion,
            String changeSummary,
            List<String> metadataChanges,
            List<RequirementChange> addedRequirements,
            List<RequirementChange> removedRequirements,
            List<RequirementChange> modifiedRequirements,
            boolean reEvaluationRecommended,
            Instant analyzedAt
    ) {
    }
}
