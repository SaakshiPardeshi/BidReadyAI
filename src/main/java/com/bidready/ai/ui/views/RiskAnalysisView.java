package com.bidready.ai.ui.views;

import com.bidready.ai.risk.service.RiskAndGapService;
import com.bidready.ai.risk.service.RiskAndGapService.RiskAndGapBundle;
import com.bidready.ai.risk.service.RiskAndGapService.RiskDto;
import com.bidready.ai.ui.components.SvgChartBuilder;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.PermitAll;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Displays the 10-Category Risk Explainability Map with category & severity SVG charts.
 */
@Route(value = "cases/:caseId/risks", layout = MainAppLayout.class)
@PageTitle("Risk Analysis | BidReady AI")
@PermitAll
public class RiskAnalysisView extends VerticalLayout implements BeforeEnterObserver {

    private static final Map<String, String> SEVERITY_COLORS = Map.of(
            "CRITICAL", "#dc2626",
            "HIGH", "#ea580c",
            "MODERATE", "#d97706",
            "LOW", "#2563eb"
    );

    private final RiskAndGapService riskAndGapService;
    private final HorizontalLayout chartsRow = new HorizontalLayout();
    private final Grid<RiskDto> grid = new Grid<>(RiskDto.class, false);

    public RiskAnalysisView(RiskAndGapService riskAndGapService) {
        this.riskAndGapService = riskAndGapService;
        setSizeFull();
        setPadding(true);

        chartsRow.setWidthFull();

        grid.addColumn(RiskDto::severity).setHeader("Severity").setAutoWidth(true);
        grid.addColumn(RiskDto::riskCategory).setHeader("Category").setAutoWidth(true);
        grid.addColumn(RiskDto::riskPoints).setHeader("Points").setAutoWidth(true);
        grid.addColumn(RiskDto::requirementCode).setHeader("Requirement").setAutoWidth(true);
        grid.addColumn(RiskDto::reason).setHeader("Reason").setFlexGrow(1);
        grid.addColumn(RiskDto::recommendedAction).setHeader("Recommended Action").setFlexGrow(1);
        grid.addColumn(RiskDto::reviewStatus).setHeader("Status").setAutoWidth(true);
        grid.setSizeFull();

        add(new H2("Risk Explainability Map & Assessments"), chartsRow, grid);
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        try {
            UUID caseId = UUID.fromString(event.getRouteParameters().get("caseId").orElse(""));
            RiskAndGapBundle bundle = riskAndGapService.getBundle(caseId);

            Map<String, Long> activeCategories = new LinkedHashMap<>();
            bundle.categoryCounts().forEach((k, v) -> {
                if (v > 0) activeCategories.put(k.name(), v);
            });

            Map<String, Long> severityCounts = new LinkedHashMap<>();
            for (RiskDto r : bundle.risks()) {
                severityCounts.merge(r.severity().name(), 1L, Long::sum);
            }

            chartsRow.removeAll();
            chartsRow.add(
                    SvgChartBuilder.donutChart(
                            "Risk Severity Breakdown",
                            severityCounts,
                            SEVERITY_COLORS,
                            String.valueOf(bundle.risks().size()),
                            "Total Risks"),
                    SvgChartBuilder.horizontalBarChart(
                            "Risks by Explainability Category",
                            activeCategories,
                            "#ea580c",
                            null)
            );
            grid.setItems(bundle.risks());
        } catch (Exception ex) {
            Notification.show("Error loading risks: " + ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }
}
