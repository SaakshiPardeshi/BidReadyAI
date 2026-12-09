package com.bidready.ai.ui.views;

import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.ui.components.SvgChartBuilder;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.bidready.ai.verification.crossdoc.CrossDocumentCheckService;
import com.bidready.ai.verification.crossdoc.CrossDocumentCheckService.CrossDocumentCheckDto;
import com.bidready.ai.verification.domain.CrossDocMatchStatus;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.spring.security.AuthenticationContext;
import jakarta.annotation.security.PermitAll;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cross-Document Comparison View: shows normalized comparisons (PAN vs GSTIN, Legal Name,
 * Turnover, FY, Address, Dates) with non-accusatory explanations and human resolution actions.
 */
@Route(value = "cases/:caseId/cross-checks", layout = MainAppLayout.class)
@PageTitle("Cross-Document Comparison | BidReady AI")
@PermitAll
public class CrossDocumentComparisonView extends VerticalLayout implements BeforeEnterObserver {

    private final CrossDocumentCheckService crossDocService;
    private final boolean canResolve;

    private final H2 heading = new H2("Cross-Document Verification");
    private final Paragraph summaryText = new Paragraph();
    private final Div chartHost = new Div();
    private final ComboBox<CrossDocMatchStatus> statusFilter = new ComboBox<>("Filter Match Status");
    private final Grid<CrossDocumentCheckDto> grid = new Grid<>(CrossDocumentCheckDto.class, false);
    private UUID caseId;

    public CrossDocumentComparisonView(
            CrossDocumentCheckService crossDocService,
            AuthenticationContext authenticationContext) {
        this.crossDocService = crossDocService;
        this.canResolve = authenticationContext.getAuthenticatedUser(BidReadyUserPrincipal.class)
                .map(u -> u.hasRole(RoleName.PROCUREMENT_OFFICER)
                        || u.hasRole(RoleName.VERIFICATION_ANALYST)
                        || u.hasRole(RoleName.SYSTEM_ADMIN))
                .orElse(false);

        setSizeFull();
        setPadding(true);

        statusFilter.setItems(CrossDocMatchStatus.values());
        statusFilter.setClearButtonVisible(true);
        statusFilter.addValueChangeListener(e -> refreshGrid());

        Button runBtn = new Button("Run Cross-Document Checks", e -> {
            try {
                crossDocService.runChecksForCase(caseId);
                refreshGrid();
                Notification.show("Cross-document verification completed")
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        runBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        HorizontalLayout toolbar = new HorizontalLayout(statusFilter, runBtn);
        toolbar.setDefaultVerticalComponentAlignment(Alignment.END);

        grid.addColumn(CrossDocumentCheckDto::checkCode).setHeader("Check").setAutoWidth(true);
        grid.addColumn(CrossDocumentCheckDto::fieldName).setHeader("Field").setAutoWidth(true);
        grid.addColumn(c -> c.leftSource() + ": " + safe(c.leftValue())).setHeader("Left Source").setAutoWidth(true);
        grid.addColumn(c -> c.rightSource() + ": " + safe(c.rightValue())).setHeader("Right Source").setAutoWidth(true);
        grid.addColumn(CrossDocumentCheckDto::matchStatus).setHeader("Classification").setAutoWidth(true);
        grid.addColumn(CrossDocumentCheckDto::explanation).setHeader("Explanation").setFlexGrow(1);
        grid.addColumn(c -> c.resolvedByHuman() ? "Resolved" : "Open").setHeader("Review").setAutoWidth(true);
        if (canResolve) {
            grid.addComponentColumn(c -> {
                Button btn = new Button(c.resolvedByHuman() ? "Reopen" : "Mark Resolved", e -> {
                    crossDocService.resolveCheck(c.id(), !c.resolvedByHuman(), null);
                    refreshGrid();
                });
                btn.addThemeVariants(ButtonVariant.LUMO_SMALL);
                return btn;
            }).setHeader("Action");
        }
        grid.setSizeFull();

        chartHost.setWidthFull();
        add(heading, summaryText, chartHost, toolbar, grid);
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        try {
            this.caseId = UUID.fromString(event.getRouteParameters().get("caseId").orElse(""));
            refreshGrid();
        } catch (Exception ex) {
            Notification.show("Error loading cross-checks: " + ex.getMessage())
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    private void refreshGrid() {
        List<CrossDocumentCheckDto> all = crossDocService.listChecksForCase(caseId);
        long materialCount = all.stream().filter(c -> c.matchStatus() == CrossDocMatchStatus.MATERIAL_INCONSISTENCY).count();
        long minorCount = all.stream().filter(c -> c.matchStatus() == CrossDocMatchStatus.MINOR_INCONSISTENCY).count();
        long formattingCount = all.stream().filter(c -> c.matchStatus() == CrossDocMatchStatus.FORMATTING_DIFFERENCE).count();
        long exactCount = all.stream().filter(c -> c.matchStatus() == CrossDocMatchStatus.EXACT_MATCH).count();
        long missingCount = all.stream().filter(c ->
                c.matchStatus() == CrossDocMatchStatus.MISSING || c.matchStatus() == CrossDocMatchStatus.UNABLE_TO_VERIFY).count();

        summaryText.setText("Total Checks: " + all.size()
                + " | Exact: " + exactCount
                + " | Formatting Diff: " + formattingCount
                + " | Minor Inconsistency: " + minorCount
                + " | Material Inconsistency: " + materialCount);

        Map<String, Long> dist = new LinkedHashMap<>();
        dist.put("EXACT_MATCH", exactCount);
        dist.put("FORMATTING_DIFFERENCE", formattingCount);
        dist.put("MINOR_INCONSISTENCY", minorCount);
        dist.put("MATERIAL_INCONSISTENCY", materialCount);
        dist.put("MISSING_OR_UNABLE", missingCount);
        Map<String, String> colors = Map.of(
                "EXACT_MATCH", "#16a34a",
                "FORMATTING_DIFFERENCE", "#2563eb",
                "MINOR_INCONSISTENCY", "#d97706",
                "MATERIAL_INCONSISTENCY", "#dc2626",
                "MISSING_OR_UNABLE", "#64748b"
        );
        chartHost.removeAll();
        chartHost.add(SvgChartBuilder.stackedDistributionBar("Cross-Document Consistency Breakdown", dist, colors));

        if (statusFilter.getValue() != null) {
            all = all.stream().filter(c -> c.matchStatus() == statusFilter.getValue()).toList();
        }
        grid.setItems(all);
    }

    private String safe(String s) {
        return s != null ? s : "-";
    }
}
