package com.bidready.ai.ui.views;

import com.bidready.ai.document.service.DocumentService;
import com.bidready.ai.document.web.DocumentDtos.DocumentSummaryDto;
import com.bidready.ai.ui.components.SvgChartBuilder;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.bidready.ai.verification.service.VerificationCaseService;
import com.bidready.ai.verification.web.VerificationDtos.CaseDocumentDto;
import com.bidready.ai.verification.web.VerificationDtos.ComplianceDashboardDto;
import com.bidready.ai.verification.web.VerificationDtos.LinkDocumentRequest;
import com.bidready.ai.verification.web.VerificationDtos.VerificationResultDto;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.PermitAll;
import org.springframework.data.domain.PageRequest;

import java.util.Map;
import java.util.UUID;

/**
 * Displays weighted compliance score, critical mandatory blocker banner, linked documents,
 * and deterministic rule evaluation results with separated confidence breakdown.
 */
@Route(value = "cases/:caseId/compliance", layout = MainAppLayout.class)
@PageTitle("Compliance Dashboard | BidReady AI")
@PermitAll
public class ComplianceDashboardView extends VerticalLayout implements BeforeEnterObserver {

    private final VerificationCaseService caseService;
    private final DocumentService documentService;

    private final H2 heading = new H2("Compliance Evaluation Dashboard");
    private final Div blockerBanner = new Div();
    private final Paragraph scoreSummary = new Paragraph();
    private final HorizontalLayout chartsRow = new HorizontalLayout();
    private final ComboBox<DocumentSummaryDto> vaultDocCombo = new ComboBox<>("Link Vault Document");
    private final Checkbox reusedCheck = new Checkbox("Reused from previous tender");
    private final Grid<CaseDocumentDto> docGrid = new Grid<>(CaseDocumentDto.class, false);
    private final Grid<VerificationResultDto> resultGrid = new Grid<>(VerificationResultDto.class, false);

    private UUID caseId;

    public ComplianceDashboardView(VerificationCaseService caseService, DocumentService documentService) {
        this.caseService = caseService;
        this.documentService = documentService;

        setWidthFull();
        setPadding(true);

        blockerBanner.getStyle()
                .set("padding", "0.75rem 1rem")
                .set("background", "#fef2f2")
                .set("border", "1px solid #ef4444")
                .set("color", "#991b1b")
                .set("border-radius", "6px")
                .set("font-weight", "600");
        blockerBanner.setVisible(false);

        vaultDocCombo.setItemLabelGenerator(d -> d.documentType() + " — " + d.title() + " (v" + d.currentVersion() + ")");
        vaultDocCombo.setWidth("340px");

        Button linkBtn = new Button("Link Document", e -> {
            if (vaultDocCombo.getValue() == null) {
                return;
            }
            try {
                caseService.linkDocument(caseId, new LinkDocumentRequest(
                        vaultDocCombo.getValue().id(), null, reusedCheck.getValue()));
                reload();
                Notification.show("Document linked to case").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });

        Button runBtn = new Button("Run Deterministic Compliance Rules", e -> {
            try {
                caseService.runComplianceEvaluation(caseId);
                reload();
                Notification.show("Compliance evaluation completed").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        runBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        Button crossDocBtn = new Button("Cross-Document Checks",
                e -> com.vaadin.flow.component.UI.getCurrent().navigate("cases/" + caseId + "/cross-checks"));
        Button risksBtn = new Button("Risk Analysis",
                e -> com.vaadin.flow.component.UI.getCurrent().navigate("cases/" + caseId + "/risks"));
        Button gapsBtn = new Button("Gap Closure",
                e -> com.vaadin.flow.component.UI.getCurrent().navigate("cases/" + caseId + "/gaps"));
        Button workspaceBtn = new Button("3-Pane Workspace",
                e -> com.vaadin.flow.component.UI.getCurrent().navigate("cases/" + caseId + "/workspace"));
        Button lineageBtn = new Button("Evidence Lineage",
                e -> com.vaadin.flow.component.UI.getCurrent().navigate("cases/" + caseId + "/lineage"));

        HorizontalLayout linkControls = new HorizontalLayout(vaultDocCombo, reusedCheck, linkBtn, runBtn);
        linkControls.setDefaultVerticalComponentAlignment(Alignment.END);
        linkControls.setWidthFull();
        reusedCheck.getStyle().set("white-space", "nowrap").set("flex-shrink", "0").set("min-width", "max-content");

        HorizontalLayout navControls = new HorizontalLayout(crossDocBtn, risksBtn, gapsBtn, workspaceBtn, lineageBtn);
        navControls.setWidthFull();

        docGrid.addColumn(CaseDocumentDto::documentType).setHeader("Type").setAutoWidth(true);
        docGrid.addColumn(CaseDocumentDto::title).setHeader("Title").setFlexGrow(1);
        docGrid.addColumn(d -> "v" + d.versionNumber()).setHeader("Ver").setAutoWidth(true);
        docGrid.addColumn(CaseDocumentDto::reuseCheckStatus).setHeader("Freshness / Reuse Check").setAutoWidth(true);
        docGrid.setHeight("160px");

        resultGrid.addColumn(VerificationResultDto::requirementCode).setHeader("Code").setAutoWidth(true);
        resultGrid.addColumn(VerificationResultDto::requirementTitle).setHeader("Requirement").setAutoWidth(true);
        resultGrid.addColumn(VerificationResultDto::criticality).setHeader("Criticality").setAutoWidth(true);
        resultGrid.addColumn(VerificationResultDto::status).setHeader("Status").setAutoWidth(true);
        resultGrid.addColumn(VerificationResultDto::explanation).setHeader("Explanation").setFlexGrow(1);
        resultGrid.addColumn(r -> r.confidenceBreakdown() != null
                ? "Certainty: " + r.confidenceBreakdown().get("verificationCertainty")
                : "-").setHeader("Confidence").setAutoWidth(true);
        resultGrid.setHeight("320px");

        chartsRow.setWidthFull();

        add(heading, blockerBanner, scoreSummary, chartsRow, linkControls, navControls,
                new H3("Linked Case Documents"), docGrid,
                new H3("Compliance Evaluation Results"), resultGrid);
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        try {
            this.caseId = UUID.fromString(event.getRouteParameters().get("caseId").orElse(""));
            vaultDocCombo.setItems(documentService.searchDocuments(null, null, PageRequest.of(0, 50)).getContent());
            reload();
        } catch (Exception ex) {
            Notification.show("Error loading case: " + ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    private void reload() {
        ComplianceDashboardDto dash = caseService.getDashboard(caseId);
        var s = dash.caseSummary();
        heading.setText(s.caseCode() + " — " + s.tenderReferenceNo() + " (" + s.bidderLegalName() + ")");
        scoreSummary.setText("Weighted Score: " + (s.overallScore() != null ? s.overallScore() + "%" : "Not Evaluated")
                + " | Mode: " + s.caseMode()
                + " | Case Status: " + s.status()
                + " | Preliminary Risk: " + (s.overallRiskLevel() != null ? s.overallRiskLevel() : "-"));

        if (s.hasCriticalBlocker()) {
            blockerBanner.setText("CRITICAL MANDATORY BLOCKER DETECTED — Eligibility blocked despite weighted score.");
            blockerBanner.setVisible(true);
        } else {
            blockerBanner.setVisible(false);
        }

        docGrid.setItems(dash.linkedDocuments());
        resultGrid.setItems(dash.results());

        chartsRow.removeAll();
        double scoreVal = s.overallScore() != null ? s.overallScore().doubleValue() : 0.0;
        Map<String, Long> statusMap = new java.util.LinkedHashMap<>();
        if (dash.statusCounts() != null) {
            dash.statusCounts().forEach((k, v) -> statusMap.put(k.name(), v));
        }
        Map<String, String> statusColors = Map.of(
                "VERIFIED_COMPLIANT", "#16a34a",
                "VERIFIED_NON_COMPLIANT", "#dc2626",
                "MISSING_EVIDENCE", "#d97706",
                "NEEDS_MANUAL_REVIEW", "#7c3aed",
                "PARTIALLY_COMPLIANT", "#2563eb",
                "UNVERIFIABLE", "#64748b"
        );
        chartsRow.add(
                SvgChartBuilder.scoreGaugeRing(
                        "Case Compliance Score",
                        scoreVal,
                        s.hasCriticalBlocker(),
                        s.hasCriticalBlocker() ? "Critical Gate Triggered — Review Gaps" : "Mode: " + s.caseMode()),
                SvgChartBuilder.horizontalBarChart(
                        "Requirement Outcomes",
                        statusMap,
                        "#2563eb",
                        statusColors)
        );
    }
}
