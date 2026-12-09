package com.bidready.ai.ui.views;

import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.dashboard.service.DashboardAnalyticsService;
import com.bidready.ai.dashboard.service.DashboardAnalyticsService.DashboardMetricsDto;
import com.bidready.ai.document.service.DocumentFreshnessService.FreshnessAlertDto;
import com.bidready.ai.ui.components.SvgChartBuilder;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.spring.security.AuthenticationContext;
import jakarta.annotation.security.PermitAll;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Live Procurement Compliance Control Center backed by PostgreSQL analytics,
 * SVG distribution charts, and document freshness alerts.
 */
@Route(value = "", layout = MainAppLayout.class)
@PageTitle("Dashboard | BidReady AI")
@PermitAll
public class DashboardView extends VerticalLayout {

    private static final Map<String, String> COMPLIANCE_COLORS = Map.of(
            "VERIFIED_COMPLIANT", "#16a34a",
            "VERIFIED_NON_COMPLIANT", "#dc2626",
            "MISSING_EVIDENCE", "#d97706",
            "NEEDS_MANUAL_REVIEW", "#7c3aed",
            "PARTIALLY_COMPLIANT", "#2563eb",
            "UNVERIFIABLE", "#64748b"
    );

    private static final Map<String, String> RISK_COLORS = Map.of(
            "CRITICAL", "#dc2626",
            "HIGH", "#ea580c",
            "MODERATE", "#d97706",
            "LOW", "#2563eb"
    );

    private static final Map<String, String> FRESHNESS_COLORS = Map.of(
            "VALID", "#16a34a",
            "EXPIRING_SOON", "#d97706",
            "EXPIRED", "#dc2626",
            "NO_EXPIRY_DATE", "#64748b"
    );

    public DashboardView(AuthenticationContext authenticationContext, DashboardAnalyticsService analyticsService) {
        setPadding(true);
        setSpacing(true);
        setSizeFull();

        H2 heading = new H2("Procurement Compliance Control Center");
        HorizontalLayout quickNav = new HorizontalLayout(
                new Button("Verification Cases", e -> UI.getCurrent().navigate(VerificationCasesView.class)),
                new Button("Document Vault", e -> UI.getCurrent().navigate(DocumentVaultView.class)),
                new Button("PDF Reports", e -> UI.getCurrent().navigate(ReportsView.class))
        );
        Button tendersBtn = new Button("Tenders", e -> UI.getCurrent().navigate(TenderManagementView.class));
        tendersBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        quickNav.add(tendersBtn);

        HorizontalLayout top = new HorizontalLayout(heading, quickNav);
        top.setWidthFull();
        top.expand(heading);
        add(top);

        authenticationContext.getAuthenticatedUser(BidReadyUserPrincipal.class).ifPresent(user ->
                add(new Paragraph("Signed in as " + user.getFullName() + " — Organization: " + user.getOrganizationName())));

        DashboardMetricsDto m = analyticsService.getLiveMetrics();

        HorizontalLayout row1 = new HorizontalLayout(
                metricCard("Tenders", String.valueOf(m.totalTenders())),
                metricCard("Active Verification Cases", String.valueOf(m.activeCases())),
                metricCard("Pending Reviews / Clarifications", String.valueOf(m.pendingReviews())),
                metricCard("Avg Compliance Score", m.averageComplianceScore() + "%")
        );
        row1.setWidthFull();

        HorizontalLayout row2 = new HorizontalLayout(
                metricCard("Verified Requirements", String.valueOf(m.verifiedRequirements())),
                metricCard("Missing Evidence", String.valueOf(m.missingEvidence())),
                metricCard("Critical Risks", String.valueOf(m.criticalRisks())),
                metricCard("Expired / <30d Docs", String.valueOf(m.expiringOrExpiredDocs()))
        );
        row2.setWidthFull();

        Map<String, Long> freshnessCounts = new LinkedHashMap<>();
        for (FreshnessAlertDto alert : m.documentFreshnessAlerts()) {
            freshnessCounts.merge(alert.status().name(), 1L, Long::sum);
        }

        HorizontalLayout charts = new HorizontalLayout(
                SvgChartBuilder.donutChart(
                        "Compliance Status Distribution",
                        m.complianceStatusCounts(),
                        COMPLIANCE_COLORS,
                        m.averageComplianceScore() + "%",
                        "Avg Score"),
                SvgChartBuilder.horizontalBarChart(
                        "Risk Severity Distribution",
                        m.riskSeverityCounts(),
                        "#dc2626",
                        RISK_COLORS),
                SvgChartBuilder.horizontalBarChart(
                        "Document Freshness Health",
                        freshnessCounts,
                        "#2563eb",
                        FRESHNESS_COLORS)
        );
        charts.setWidthFull();

        Grid<FreshnessAlertDto> freshnessGrid = new Grid<>(FreshnessAlertDto.class, false);
        freshnessGrid.addColumn(FreshnessAlertDto::documentType).setHeader("Doc Type").setAutoWidth(true);
        freshnessGrid.addColumn(FreshnessAlertDto::title).setHeader("Title").setFlexGrow(1);
        freshnessGrid.addColumn(FreshnessAlertDto::status).setHeader("Freshness").setAutoWidth(true);
        freshnessGrid.addColumn(FreshnessAlertDto::message).setHeader("Alert").setFlexGrow(1);
        freshnessGrid.setItems(m.documentFreshnessAlerts());
        freshnessGrid.setHeight("210px");

        add(row1, row2, charts, new H3("Live Document Freshness & Renewal Alerts"), freshnessGrid);
    }

    private Div metricCard(String label, String value) {
        Div card = new Div();
        card.getStyle()
                .set("padding", "0.9rem 1.15rem")
                .set("border", "1px solid var(--lumo-contrast-20pct)")
                .set("border-radius", "8px")
                .set("flex", "1")
                .set("background", "var(--lumo-base-color)");
        Paragraph title = new Paragraph(label);
        title.getStyle().set("margin", "0").set("font-size", "0.85rem").set("color", "var(--lumo-secondary-text-color)");
        H2 num = new H2(value);
        num.getStyle().set("margin", "0.25rem 0 0 0");
        card.add(title, num);
        return card;
    }
}
