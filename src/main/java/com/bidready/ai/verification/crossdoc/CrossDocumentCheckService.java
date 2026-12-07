package com.bidready.ai.verification.crossdoc;

import com.bidready.ai.auth.security.AccessGuardService;
import com.bidready.ai.bidder.domain.Bidder;
import com.bidready.ai.bidder.domain.BidderFinancial;
import com.bidready.ai.bidder.domain.BidderProfile;
import com.bidready.ai.bidder.repository.BidderFinancialRepository;
import com.bidready.ai.bidder.repository.BidderProfileRepository;
import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.document.domain.DocumentVersion;
import com.bidready.ai.document.domain.ExtractedDocumentField;
import com.bidready.ai.document.repository.ExtractedDocumentFieldRepository;
import com.bidready.ai.verification.domain.CaseDocument;
import com.bidready.ai.verification.domain.CrossDocMatchStatus;
import com.bidready.ai.verification.domain.CrossDocumentCheck;
import com.bidready.ai.verification.domain.VerificationCase;
import com.bidready.ai.verification.repository.CaseDocumentRepository;
import com.bidready.ai.verification.repository.CrossDocumentCheckRepository;
import com.bidready.ai.verification.repository.VerificationCaseRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Executes structured cross-document consistency checks across Digital Twin baseline
 * assertions and extracted document fields linked to a verification case.
 */
@Service
public class CrossDocumentCheckService {

    private final VerificationCaseRepository caseRepository;
    private final CaseDocumentRepository caseDocumentRepository;
    private final ExtractedDocumentFieldRepository fieldRepository;
    private final BidderProfileRepository profileRepository;
    private final BidderFinancialRepository financialRepository;
    private final CrossDocumentCheckRepository checkRepository;
    private final FieldNormalizer normalizer;
    private final CrossDocumentComparator comparator;
    private final AccessGuardService accessGuard;

    public CrossDocumentCheckService(
            VerificationCaseRepository caseRepository,
            CaseDocumentRepository caseDocumentRepository,
            ExtractedDocumentFieldRepository fieldRepository,
            BidderProfileRepository profileRepository,
            BidderFinancialRepository financialRepository,
            CrossDocumentCheckRepository checkRepository,
            FieldNormalizer normalizer,
            CrossDocumentComparator comparator,
            AccessGuardService accessGuard) {
        this.caseRepository = caseRepository;
        this.caseDocumentRepository = caseDocumentRepository;
        this.fieldRepository = fieldRepository;
        this.profileRepository = profileRepository;
        this.financialRepository = financialRepository;
        this.checkRepository = checkRepository;
        this.normalizer = normalizer;
        this.comparator = comparator;
        this.accessGuard = accessGuard;
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','BIDDER')")
    @Transactional
    public List<CrossDocumentCheckDto> runChecksForCase(UUID caseId) {
        VerificationCase vCase = caseRepository.findWithGraphById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + caseId));
        accessGuard.assertCanAccessOrganization(vCase.getBidder().getOrganization().getId());

        Bidder bidder = vCase.getBidder();
        BidderProfile profile = profileRepository.findByBidderId(bidder.getId()).orElse(null);
        List<CaseDocument> caseDocs = caseDocumentRepository.findByVerificationCaseId(caseId);

        List<DocFieldRef> allFields = new ArrayList<>();
        for (CaseDocument cd : caseDocs) {
            DocumentVersion dv = cd.getDocumentVersion();
            for (ExtractedDocumentField f : fieldRepository.findByDocumentVersionIdOrderByFieldKeyAsc(dv.getId())) {
                allFields.add(new DocFieldRef(dv, f));
            }
        }

        checkRepository.deleteByVerificationCaseId(caseId);
        checkRepository.flush();

        List<CrossDocumentCheck> saved = new ArrayList<>();

        // 1. PAN vs PAN embedded inside GSTIN
        checkPanVsGstin(vCase, profile, allFields, saved);

        // 2. Legal Company Name consistency across documents vs Digital Twin
        checkPairwiseField(vCase, "XDOC_COMPANY_NAME", "COMPANY_NAME",
                bidder.getLegalName(), allFields, saved,
                (l, r) -> comparator.compareCompanyNames(l, r));

        // 3. GSTIN consistency across multiple documents
        checkPairwiseField(vCase, "XDOC_GSTIN_CONSISTENCY", "GSTIN",
                profile != null ? profile.getGstinNormalized() : null, allFields, saved,
                (l, r) -> comparator.compareIdentifiers("GSTIN", l, r));

        // 4. Address consistency
        checkPairwiseField(vCase, "XDOC_ADDRESS_CONSISTENCY", "REGISTERED_ADDRESS",
                profile != null ? profile.getRegisteredAddress() : null, allFields, saved,
                (l, r) -> comparator.compareAddresses(l, r));

        // 5. Financial Year & Turnover consistency
        checkTurnoverAndFyConsistency(vCase, profile, allFields, saved);

        // 6. Signatory consistency
        checkPairwiseField(vCase, "XDOC_SIGNATORY_CONSISTENCY", "SIGNATORY_NAME",
                null, allFields, saved,
                (l, r) -> comparator.compareCompanyNames(l, r));

        // 7. Issue Date vs Expiry Date chronological sanity per document
        checkDateOrderSanity(vCase, caseDocs, saved);

        return saved.stream().map(this::toDto).toList();
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST','AUDITOR','BIDDER')")
    @Transactional(readOnly = true)
    public List<CrossDocumentCheckDto> listChecksForCase(UUID caseId) {
        VerificationCase vCase = caseRepository.findWithGraphById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Verification case not found: " + caseId));
        accessGuard.assertCanAccessOrganization(vCase.getBidder().getOrganization().getId());
        return checkRepository.findByVerificationCaseIdOrderByCheckedAtDesc(caseId).stream()
                .map(this::toDto)
                .toList();
    }

    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','PROCUREMENT_OFFICER','VERIFICATION_ANALYST')")
    @Transactional
    public CrossDocumentCheckDto resolveCheck(UUID checkId, boolean resolved, String resolutionNote) {
        CrossDocumentCheck check = checkRepository.findById(checkId)
                .orElseThrow(() -> new ResourceNotFoundException("Cross-document check not found: " + checkId));
        check.setResolvedByHuman(resolved);
        if (resolutionNote != null && !resolutionNote.isBlank()) {
            check.setExplanation(check.getExplanation() + " [Human Note: " + resolutionNote.trim() + "]");
        }
        return toDto(checkRepository.save(check));
    }

    private void checkPanVsGstin(
            VerificationCase vCase, BidderProfile profile, List<DocFieldRef> allFields, List<CrossDocumentCheck> out) {
        DocFieldRef panDocField = findFirstField(allFields, "PAN");
        DocFieldRef gstDocField = findFirstField(allFields, "GSTIN");

        String panVal = panDocField != null ? panDocField.field().getFieldValue()
                : (profile != null ? profile.getPanNormalized() : null);
        String gstinVal = gstDocField != null ? gstDocField.field().getFieldValue()
                : (profile != null ? profile.getGstinNormalized() : null);

        if (panVal == null && gstinVal == null) {
            return;
        }
        String embeddedPan = normalizer.extractPanFromGstin(gstinVal).orElse(null);
        var outcome = comparator.compareIdentifiers("PAN vs GSTIN-Embedded PAN", panVal, embeddedPan);
        out.add(checkRepository.save(new CrossDocumentCheck(
                vCase, "XDOC_PAN_VS_GSTIN", "PAN_VS_GSTIN",
                panDocField != null ? panDocField.docVer() : null, panVal,
                gstDocField != null ? gstDocField.docVer() : null, gstinVal,
                outcome.status(), outcome.explanation())));
    }

    private void checkPairwiseField(
            VerificationCase vCase,
            String checkCode,
            String fieldKey,
            String baselineProfileValue,
            List<DocFieldRef> allFields,
            List<CrossDocumentCheck> out,
            java.util.function.BiFunction<String, String, CrossDocumentComparator.ComparisonOutcome> fn) {
        List<DocFieldRef> matches = allFields.stream()
                .filter(f -> f.field().getFieldKey().equalsIgnoreCase(fieldKey))
                .toList();

        if (matches.isEmpty()) {
            return;
        }

        if (baselineProfileValue != null && !baselineProfileValue.isBlank()) {
            DocFieldRef first = matches.getFirst();
            var outcome = fn.apply(baselineProfileValue, first.field().getFieldValue());
            out.add(checkRepository.save(new CrossDocumentCheck(
                    vCase, checkCode + "_TWIN", fieldKey,
                    null, baselineProfileValue,
                    first.docVer(), first.field().getFieldValue(),
                    outcome.status(), outcome.explanation())));
        }

        for (int i = 0; i < matches.size() - 1; i++) {
            DocFieldRef left = matches.get(i);
            DocFieldRef right = matches.get(i + 1);
            if (left.docVer().getId().equals(right.docVer().getId())) {
                continue;
            }
            var outcome = fn.apply(left.field().getFieldValue(), right.field().getFieldValue());
            out.add(checkRepository.save(new CrossDocumentCheck(
                    vCase, checkCode, fieldKey,
                    left.docVer(), left.field().getFieldValue(),
                    right.docVer(), right.field().getFieldValue(),
                    outcome.status(), outcome.explanation())));
        }
    }

    private void checkTurnoverAndFyConsistency(
            VerificationCase vCase, BidderProfile profile, List<DocFieldRef> allFields, List<CrossDocumentCheck> out) {
        List<DocFieldRef> turnoverFields = allFields.stream()
                .filter(f -> f.field().getFieldKey().equalsIgnoreCase("ANNUAL_TURNOVER_INR"))
                .toList();
        if (turnoverFields.size() >= 2) {
            DocFieldRef left = turnoverFields.get(0);
            DocFieldRef right = turnoverFields.get(1);
            var outcome = comparator.compareMonetaryAmounts(
                    "Annual Turnover", left.field().getFieldValue(), right.field().getFieldValue());
            out.add(checkRepository.save(new CrossDocumentCheck(
                    vCase, "XDOC_TURNOVER_DOCS", "ANNUAL_TURNOVER_INR",
                    left.docVer(), left.field().getFieldValue(),
                    right.docVer(), right.field().getFieldValue(),
                    outcome.status(), outcome.explanation())));
        } else if (turnoverFields.size() == 1 && profile != null) {
            DocFieldRef docTurnover = turnoverFields.getFirst();
            List<BidderFinancial> fins = financialRepository.findByBidderProfileIdOrderByFinancialYearDesc(profile.getId());
            if (!fins.isEmpty()) {
                BidderFinancial latest = fins.getFirst();
                var outcome = comparator.compareMonetaryAmounts(
                        "Annual Turnover (" + latest.getFinancialYear() + ")",
                        latest.getAnnualTurnoverInr().toPlainString(),
                        docTurnover.field().getFieldValue());
                out.add(checkRepository.save(new CrossDocumentCheck(
                        vCase, "XDOC_TURNOVER_TWIN", "ANNUAL_TURNOVER_INR",
                        null, latest.getAnnualTurnoverInr().toPlainString(),
                        docTurnover.docVer(), docTurnover.field().getFieldValue(),
                        outcome.status(), outcome.explanation())));
            }
        }

        checkPairwiseField(vCase, "XDOC_FINANCIAL_YEAR", "FINANCIAL_YEAR",
                null, allFields, out, comparator::compareFinancialYears);
    }

    private void checkDateOrderSanity(VerificationCase vCase, List<CaseDocument> caseDocs, List<CrossDocumentCheck> out) {
        for (CaseDocument cd : caseDocs) {
            DocumentVersion dv = cd.getDocumentVersion();
            LocalDate issue = dv.getIssueDate();
            LocalDate expiry = dv.getExpiryDate();
            if (issue != null && expiry != null && expiry.isBefore(issue)) {
                out.add(checkRepository.save(new CrossDocumentCheck(
                        vCase, "XDOC_DATE_ORDER", "ISSUE_VS_EXPIRY",
                        dv, issue.toString(), dv, expiry.toString(),
                        CrossDocMatchStatus.MATERIAL_INCONSISTENCY,
                        "Document expiry date (" + expiry + ") precedes issue date (" + issue + "); date entry or OCR review required.")));
            }
        }
    }

    private DocFieldRef findFirstField(List<DocFieldRef> all, String key) {
        return all.stream()
                .filter(f -> f.field().getFieldKey().equalsIgnoreCase(key))
                .findFirst()
                .orElse(null);
    }

    private CrossDocumentCheckDto toDto(CrossDocumentCheck c) {
        return new CrossDocumentCheckDto(
                c.getId(),
                c.getCheckCode(),
                c.getFieldName(),
                c.getLeftDocVersion() != null ? c.getLeftDocVersion().getDocument().getTitle() : "Digital Twin Baseline",
                c.getLeftValue(),
                c.getRightDocVersion() != null ? c.getRightDocVersion().getDocument().getTitle() : "Digital Twin Baseline",
                c.getRightValue(),
                c.getMatchStatus(),
                c.getExplanation(),
                c.isResolvedByHuman(),
                c.getCheckedAt()
        );
    }

    private record DocFieldRef(DocumentVersion docVer, ExtractedDocumentField field) {
    }

    public record CrossDocumentCheckDto(
            UUID id,
            String checkCode,
            String fieldName,
            String leftSource,
            String leftValue,
            String rightSource,
            String rightValue,
            CrossDocMatchStatus matchStatus,
            String explanation,
            boolean resolvedByHuman,
            Instant checkedAt
    ) {
    }
}
