package com.bidready.ai.ui.views;

import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.compliance.domain.ComplianceStatus;
import com.bidready.ai.copilot.service.GroundedCopilotService;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.bidready.ai.verification.domain.CaseStatus;
import com.bidready.ai.verification.service.VerificationCaseService;
import com.bidready.ai.verification.service.VerificationWorkspaceService;
import com.bidready.ai.verification.web.WorkspaceDtos.AddCommentRequest;
import com.bidready.ai.verification.web.WorkspaceDtos.ClarificationCreateRequest;
import com.bidready.ai.verification.web.WorkspaceDtos.ClarificationDto;
import com.bidready.ai.verification.web.WorkspaceDtos.ClarificationRespondRequest;
import com.bidready.ai.verification.web.WorkspaceDtos.FinalDecisionRequest;
import com.bidready.ai.verification.web.WorkspaceDtos.OverrideRequirementRequest;
import com.bidready.ai.verification.web.WorkspaceDtos.WorkspaceExtractedFieldDto;
import com.bidready.ai.verification.web.WorkspaceDtos.WorkspaceRequirementItemDto;
import com.bidready.ai.verification.web.WorkspaceDtos.WorkspaceSnapshotDto;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H4;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.QueryParameters;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.spring.security.AuthenticationContext;
import jakarta.annotation.security.PermitAll;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Focused 3-Pane Procurement Verification Workspace:
 * LEFT: Requirement list + filters | CENTER: Clause, evaluation & officer actions |
 * RIGHT: Extracted evidence, cross-checks, comments/clarifications & Grounded Copilot.
 */
@Route(value = "cases/:caseId/workspace", layout = MainAppLayout.class)
@PageTitle("Verification Workspace | BidReady AI")
@PermitAll
public class VerificationWorkspaceView extends VerticalLayout implements BeforeEnterObserver {

    private final VerificationWorkspaceService workspaceService;
    private final VerificationCaseService caseService;
    private final GroundedCopilotService copilotService;
    private final boolean canReviewOrOverride;
    private final boolean canFinalDecide;

    private final H2 heading = new H2("3-Pane Verification Workspace");
    private final Paragraph summaryLine = new Paragraph();
    private final Div blockerBanner = new Div();

    // Left pane controls
    private final TextField searchBox = new TextField("Filter Requirements");
    private final ComboBox<ComplianceStatus> statusFilter = new ComboBox<>("Status");
    private final Grid<WorkspaceRequirementItemDto> reqGrid = new Grid<>(WorkspaceRequirementItemDto.class, false);

    // Center pane details
    private final H4 reqTitle = new H4("Select a requirement from the left pane");
    private final Paragraph clausePara = new Paragraph();
    private final Paragraph evaluationPara = new Paragraph();
    private final Paragraph riskActionPara = new Paragraph();

    // Right pane details
    private final Grid<WorkspaceExtractedFieldDto> evidenceGrid = new Grid<>(WorkspaceExtractedFieldDto.class, false);
    private final Paragraph crossCheckPara = new Paragraph();
    private final Grid<ClarificationDto> clarificationGrid = new Grid<>(ClarificationDto.class, false);
    private final Paragraph historyPara = new Paragraph();
    private final TextField copilotQuestion = new TextField("Ask Grounded Copilot");
    private final TextArea copilotAnswerBox = new TextArea("Grounded Answer & Citations");

    private UUID caseId;
    private WorkspaceSnapshotDto snapshot;
    private WorkspaceRequirementItemDto selectedReq;

    public VerificationWorkspaceView(
            VerificationWorkspaceService workspaceService,
            VerificationCaseService caseService,
            GroundedCopilotService copilotService,
            AuthenticationContext authenticationContext) {
        this.workspaceService = workspaceService;
        this.caseService = caseService;
        this.copilotService = copilotService;

        var principalOpt = authenticationContext.getAuthenticatedUser(BidReadyUserPrincipal.class);
        this.canReviewOrOverride = principalOpt.map(u ->
                u.hasRole(RoleName.SYSTEM_ADMIN) || u.hasRole(RoleName.PROCUREMENT_OFFICER) || u.hasRole(RoleName.VERIFICATION_ANALYST))
                .orElse(false);
        this.canFinalDecide = principalOpt.map(u ->
                u.hasRole(RoleName.SYSTEM_ADMIN) || u.hasRole(RoleName.PROCUREMENT_OFFICER))
                .orElse(false);

        setSizeFull();
        setPadding(true);

        blockerBanner.getStyle()
                .set("padding", "0.5rem 0.9rem")
                .set("background", "#fef2f2")
                .set("border", "1px solid #ef4444")
                .set("color", "#991b1b")
                .set("border-radius", "6px")
                .set("font-weight", "600");
        blockerBanner.setVisible(false);

        Button rerunBtn = new Button("Re-Run Rules", e -> {
            caseService.runComplianceEvaluation(caseId);
            reload();
            Notification.show("Compliance rules re-run").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        });
        Button reportsBtn = new Button("PDF Reports", e ->
                UI.getCurrent().navigate("reports", QueryParameters.simple(Map.of("caseId", caseId.toString()))));
        Button lineageBtn = new Button("Evidence Lineage", e ->
                UI.getCurrent().navigate("cases/" + caseId + "/lineage"));
        Button finalDecisionBtn = new Button("Final Case Decision", e -> openFinalDecisionDialog());
        finalDecisionBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        finalDecisionBtn.setVisible(canFinalDecide);

        HorizontalLayout topActions = new HorizontalLayout(heading, rerunBtn, reportsBtn, lineageBtn, finalDecisionBtn);
        topActions.setWidthFull();
        topActions.setDefaultVerticalComponentAlignment(Alignment.CENTER);
        topActions.expand(heading);

        // Build 3 Panes
        VerticalLayout leftPane = buildLeftPane();
        leftPane.setWidth("28%");
        leftPane.setHeightFull();

        VerticalLayout centerPane = buildCenterPane();
        centerPane.setWidth("40%");
        centerPane.setHeightFull();

        VerticalLayout rightPane = buildRightPane();
        rightPane.setWidth("32%");
        rightPane.setHeightFull();

        HorizontalLayout split = new HorizontalLayout(leftPane, centerPane, rightPane);
        split.setSizeFull();
        split.setSpacing(true);

        add(topActions, blockerBanner, summaryLine, split);
        expand(split);
    }

    private VerticalLayout buildLeftPane() {
        searchBox.setPlaceholder("Code or title...");
        searchBox.setWidthFull();
        searchBox.addValueChangeListener(e -> applyReqFilter());

        statusFilter.setItems(ComplianceStatus.values());
        statusFilter.setClearButtonVisible(true);
        statusFilter.setWidthFull();
        statusFilter.addValueChangeListener(e -> applyReqFilter());

        reqGrid.addColumn(WorkspaceRequirementItemDto::requirementCode).setHeader("Code").setAutoWidth(true);
        reqGrid.addColumn(WorkspaceRequirementItemDto::status).setHeader("Status").setAutoWidth(true);
        reqGrid.addColumn(WorkspaceRequirementItemDto::criticality).setHeader("Crit").setAutoWidth(true);
        reqGrid.setSizeFull();
        reqGrid.asSingleSelect().addValueChangeListener(e -> showRequirement(e.getValue()));

        VerticalLayout pane = new VerticalLayout(new H4("Requirements"), searchBox, statusFilter, reqGrid);
        pane.setPadding(true);
        pane.getStyle().set("border", "1px solid var(--lumo-contrast-20pct)").set("border-radius", "6px");
        return pane;
    }

    private VerticalLayout buildCenterPane() {
        Button confirmBtn = new Button("Confirm", e -> openOverrideDialog(ComplianceStatus.VERIFIED_COMPLIANT));
        confirmBtn.addThemeVariants(ButtonVariant.LUMO_SUCCESS);
        Button rejectBtn = new Button("Reject", e -> openOverrideDialog(ComplianceStatus.VERIFIED_NON_COMPLIANT));
        rejectBtn.addThemeVariants(ButtonVariant.LUMO_ERROR);
        Button reviewBtn = new Button("Request Review", e -> openOverrideDialog(ComplianceStatus.NEEDS_MANUAL_REVIEW));
        Button overrideBtn = new Button("Override...", e -> openOverrideDialog(null));
        Button clarifyBtn = new Button("Clarification", e -> openClarificationDialog());
        Button commentBtn = new Button("Comment", e -> openCommentDialog());

        confirmBtn.setVisible(canReviewOrOverride);
        rejectBtn.setVisible(canReviewOrOverride);
        reviewBtn.setVisible(canReviewOrOverride);
        overrideBtn.setVisible(canReviewOrOverride);
        clarifyBtn.setVisible(canReviewOrOverride);

        HorizontalLayout actionRow1 = new HorizontalLayout(confirmBtn, rejectBtn, reviewBtn);
        HorizontalLayout actionRow2 = new HorizontalLayout(overrideBtn, clarifyBtn, commentBtn);

        VerticalLayout pane = new VerticalLayout(
                reqTitle,
                new Paragraph("Tender Clause:"), clausePara,
                new Paragraph("Evaluation & Rule Reasoning:"), evaluationPara,
                new Paragraph("Risk & Recommended Action:"), riskActionPara,
                actionRow1, actionRow2
        );
        pane.setPadding(true);
        pane.getStyle().set("border", "1px solid var(--lumo-contrast-20pct)").set("border-radius", "6px");
        return pane;
    }

    private VerticalLayout buildRightPane() {
        evidenceGrid.addColumn(WorkspaceExtractedFieldDto::documentType).setHeader("Doc").setAutoWidth(true);
        evidenceGrid.addColumn(WorkspaceExtractedFieldDto::fieldKey).setHeader("Field").setAutoWidth(true);
        evidenceGrid.addColumn(WorkspaceExtractedFieldDto::fieldValue).setHeader("Value").setFlexGrow(1);
        evidenceGrid.addColumn(f -> f.pageNumber() != null ? "p." + f.pageNumber() : "-").setHeader("Pg").setAutoWidth(true);
        evidenceGrid.setHeight("160px");

        clarificationGrid.addColumn(ClarificationDto::subject).setHeader("Clarification").setFlexGrow(1);
        clarificationGrid.addColumn(ClarificationDto::status).setHeader("Status").setAutoWidth(true);
        clarificationGrid.addComponentColumn(c -> {
            Button reply = new Button("Respond", e -> openRespondClarificationDialog(c));
            reply.setVisible(c.bidderResponse() == null);
            return reply;
        }).setHeader("Action").setAutoWidth(true);
        clarificationGrid.setHeight("130px");

        copilotQuestion.setWidthFull();
        copilotQuestion.setPlaceholder("e.g. What is the GSTIN or turnover evidence?");
        Button askBtn = new Button("Ask Copilot", e -> askCopilot());
        copilotAnswerBox.setReadOnly(true);
        copilotAnswerBox.setWidthFull();
        copilotAnswerBox.setHeight("110px");

        VerticalLayout pane = new VerticalLayout(
                new H4("Evidence & Cross-Checks"),
                evidenceGrid,
                crossCheckPara,
                new H4("Clarifications & History"),
                clarificationGrid,
                historyPara,
                new H4("Evidence-Grounded Copilot"),
                new HorizontalLayout(copilotQuestion, askBtn),
                copilotAnswerBox
        );
        pane.setPadding(true);
        pane.getStyle().set("border", "1px solid var(--lumo-contrast-20pct)").set("border-radius", "6px");
        return pane;
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        try {
            this.caseId = UUID.fromString(event.getRouteParameters().get("caseId").orElse(""));
            reload();
        } catch (Exception ex) {
            Notification.show("Unable to open workspace: " + ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    private void reload() {
        this.snapshot = workspaceService.getWorkspace(caseId);
        var s = snapshot.caseSummary();
        heading.setText("Workspace: " + s.caseCode() + " (" + s.tenderReferenceNo() + ")");
        summaryLine.setText("Bidder: " + s.bidderLegalName()
                + " | Score: " + (s.overallScore() != null ? s.overallScore() + "%" : "N/A")
                + " | Status: " + s.status()
                + " | Risk: " + (s.overallRiskLevel() != null ? s.overallRiskLevel() : "-"));
        blockerBanner.setVisible(s.hasCriticalBlocker());
        if (s.hasCriticalBlocker()) {
            blockerBanner.setText("CRITICAL MANDATORY BLOCKER — Human officer override or valid evidence required before approval.");
        }

        applyReqFilter();
        evidenceGrid.setItems(snapshot.extractedFields());
        clarificationGrid.setItems(snapshot.clarifications());

        long mismatches = snapshot.crossChecks().stream()
                .filter(c -> c.matchStatus().name().contains("INCONSISTENCY")).count();
        crossCheckPara.setText("Cross-checks: " + snapshot.crossChecks().size() + " | Inconsistencies: " + mismatches);
        historyPara.setText("Comments: " + snapshot.comments().size()
                + " | Human Decisions/Overrides: " + snapshot.humanDecisions().size());

        if (!snapshot.requirements().isEmpty()) {
            UUID prevId = selectedReq != null ? selectedReq.requirementId() : null;
            WorkspaceRequirementItemDto toSelect = snapshot.requirements().stream()
                    .filter(r -> prevId != null && r.requirementId().equals(prevId))
                    .findFirst().orElse(snapshot.requirements().get(0));
            reqGrid.select(toSelect);
            showRequirement(toSelect);
        }
    }

    private void applyReqFilter() {
        if (snapshot == null) {
            return;
        }
        String term = searchBox.getValue() != null ? searchBox.getValue().trim().toLowerCase(Locale.ROOT) : "";
        ComplianceStatus st = statusFilter.getValue();
        List<WorkspaceRequirementItemDto> filtered = snapshot.requirements().stream()
                .filter(r -> term.isEmpty()
                        || r.requirementCode().toLowerCase(Locale.ROOT).contains(term)
                        || r.title().toLowerCase(Locale.ROOT).contains(term))
                .filter(r -> st == null || r.status() == st)
                .toList();
        reqGrid.setItems(filtered);
    }

    private void showRequirement(WorkspaceRequirementItemDto item) {
        this.selectedReq = item;
        if (item == null) {
            return;
        }
        reqTitle.setText(item.requirementCode() + " — " + item.title() + " [" + item.criticality() + "]");
        clausePara.setText((item.clauseReference() != null ? "[" + item.clauseReference() + "] " : "") + item.originalClause());
        evaluationPara.setText("Status: " + item.status()
                + (item.overridden() ? " (OVERRIDDEN)" : "")
                + " | Rule: " + item.ruleCode() + " (" + item.ruleVersion() + ")"
                + " | Source: " + item.verificationLabel()
                + " — " + item.explanation());

        String riskSummary = snapshot.risks().stream()
                .filter(rk -> item.requirementCode().equals(rk.requirementCode()))
                .map(rk -> rk.severity() + " [" + rk.riskCategory() + "]: " + rk.recommendedAction())
                .findFirst().orElse("No open risk flagged for this requirement.");
        riskActionPara.setText(riskSummary);
    }

    private void askCopilot() {
        try {
            var ans = copilotService.askQuestion(caseId, copilotQuestion.getValue());
            String cites = ans.citations().isEmpty() ? "" : "\nCitations: " + String.join(" | ", ans.citations());
            copilotAnswerBox.setValue("[" + ans.retrievalMode() + "] " + ans.answer() + cites);
        } catch (Exception ex) {
            Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    private void openOverrideDialog(ComplianceStatus preset) {
        if (selectedReq == null) {
            Notification.show("Select a requirement first").addThemeVariants(NotificationVariant.LUMO_ERROR);
            return;
        }
        Dialog d = new Dialog();
        d.setHeaderTitle("Override Requirement " + selectedReq.requirementCode());
        ComboBox<ComplianceStatus> statusBox = new ComboBox<>("Target Status");
        statusBox.setItems(ComplianceStatus.values());
        statusBox.setValue(preset != null ? preset : selectedReq.status());
        TextArea reason = new TextArea("Mandatory Audit Justification");
        reason.setWidthFull();
        d.add(new VerticalLayout(statusBox, reason));
        d.getFooter().add(new Button("Save Override", e -> {
            try {
                workspaceService.overrideRequirement(caseId, selectedReq.requirementId(),
                        new OverrideRequirementRequest(statusBox.getValue(), reason.getValue()));
                d.close();
                reload();
                Notification.show("Requirement overridden").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        }));
        d.open();
    }

    private void openFinalDecisionDialog() {
        Dialog d = new Dialog();
        d.setHeaderTitle("Record Final Procurement Decision");
        ComboBox<CaseStatus> decisionBox = new ComboBox<>("Final Eligibility Decision");
        decisionBox.setItems(CaseStatus.APPROVED_ELIGIBLE, CaseStatus.CONDITIONALLY_ELIGIBLE, CaseStatus.REJECTED_NON_COMPLIANT);
        TextArea reason = new TextArea("Officer Justification");
        reason.setWidthFull();
        d.add(new VerticalLayout(decisionBox, reason));
        d.getFooter().add(new Button("Record Decision", e -> {
            try {
                workspaceService.recordFinalDecision(caseId,
                        new FinalDecisionRequest(decisionBox.getValue(), reason.getValue()));
                d.close();
                reload();
                Notification.show("Final human decision recorded").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        }));
        d.open();
    }

    private void openClarificationDialog() {
        Dialog d = new Dialog();
        d.setHeaderTitle("Request Bidder Clarification");
        TextField subject = new TextField("Subject");
        subject.setWidthFull();
        TextArea msg = new TextArea("Clarification Question");
        msg.setWidthFull();
        d.add(new VerticalLayout(subject, msg));
        d.getFooter().add(new Button("Send Clarification", e -> {
            try {
                workspaceService.requestClarification(caseId, new ClarificationCreateRequest(
                        selectedReq != null ? selectedReq.requirementId() : null,
                        subject.getValue(), msg.getValue(), null));
                d.close();
                reload();
                Notification.show("Clarification sent").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        }));
        d.open();
    }

    private void openRespondClarificationDialog(ClarificationDto cr) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Respond to: " + cr.subject());
        TextArea resp = new TextArea("Response");
        resp.setWidthFull();
        d.add(new VerticalLayout(new Paragraph(cr.message()), resp));
        d.getFooter().add(new Button("Submit Response", e -> {
            try {
                workspaceService.respondToClarification(cr.id(), new ClarificationRespondRequest(resp.getValue()));
                d.close();
                reload();
                Notification.show("Response submitted").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        }));
        d.open();
    }

    private void openCommentDialog() {
        Dialog d = new Dialog();
        d.setHeaderTitle("Add Officer Comment");
        TextArea txt = new TextArea("Comment");
        txt.setWidthFull();
        d.add(txt);
        d.getFooter().add(new Button("Save Comment", e -> {
            try {
                workspaceService.addComment(caseId, new AddCommentRequest(
                        selectedReq != null ? selectedReq.requirementId() : null, txt.getValue()));
                d.close();
                reload();
                Notification.show("Comment added").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        }));
        d.open();
    }
}
