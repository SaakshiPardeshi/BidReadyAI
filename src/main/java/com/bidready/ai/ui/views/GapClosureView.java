package com.bidready.ai.ui.views;

import com.bidready.ai.risk.domain.GapClosureStatus;
import com.bidready.ai.risk.service.RiskAndGapService;
import com.bidready.ai.risk.service.RiskAndGapService.GapClosureDto;
import com.bidready.ai.risk.service.RiskAndGapService.RecommendationDto;
import com.bidready.ai.risk.service.RiskAndGapService.RiskAndGapBundle;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.PermitAll;

import java.util.UUID;

/**
 * Guided Compliance Gap Closure Assistant & Actionable Recommendations view.
 */
@Route(value = "cases/:caseId/gaps", layout = MainAppLayout.class)
@PageTitle("Gap Closure | BidReady AI")
@PermitAll
public class GapClosureView extends VerticalLayout implements BeforeEnterObserver {

    private final RiskAndGapService riskAndGapService;
    private final Grid<GapClosureDto> gapGrid = new Grid<>(GapClosureDto.class, false);
    private final Grid<RecommendationDto> recGrid = new Grid<>(RecommendationDto.class, false);
    private UUID caseId;

    public GapClosureView(RiskAndGapService riskAndGapService) {
        this.riskAndGapService = riskAndGapService;
        setSizeFull();
        setPadding(true);

        gapGrid.addColumn(GapClosureDto::priority).setHeader("Priority").setAutoWidth(true);
        gapGrid.addColumn(GapClosureDto::missingOrWeakItem).setHeader("Missing / Weak Evidence").setAutoWidth(true);
        gapGrid.addColumn(GapClosureDto::clauseReference).setHeader("Clause").setAutoWidth(true);
        gapGrid.addColumn(GapClosureDto::actionRequired).setHeader("Action Required").setFlexGrow(1);
        gapGrid.addColumn(GapClosureDto::whereToObtain).setHeader("Where to Obtain").setFlexGrow(1);
        gapGrid.addComponentColumn(g -> {
            ComboBox<GapClosureStatus> statusBox = new ComboBox<>();
            statusBox.setItems(GapClosureStatus.values());
            statusBox.setValue(g.progressStatus());
            statusBox.addValueChangeListener(ev -> {
                if (ev.isFromClient() && ev.getValue() != null) {
                    riskAndGapService.updateGapStatus(g.id(), ev.getValue());
                    Notification.show("Gap status updated").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                }
            });
            return statusBox;
        }).setHeader("Progress").setAutoWidth(true);
        gapGrid.setHeight("280px");

        recGrid.addColumn(RecommendationDto::priority).setHeader("Priority").setAutoWidth(true);
        recGrid.addColumn(RecommendationDto::problemSummary).setHeader("Problem").setAutoWidth(true);
        recGrid.addColumn(RecommendationDto::actionText).setHeader("Recommended Action").setFlexGrow(1);
        recGrid.addColumn(RecommendationDto::ownerRole).setHeader("Owner Role").setAutoWidth(true);
        recGrid.addColumn(RecommendationDto::dueDate).setHeader("Due Date").setAutoWidth(true);
        recGrid.setHeight("240px");

        add(new H2("Compliance Gap Closure Assistant"), gapGrid, new H3("Actionable Recommendations"), recGrid);
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        try {
            this.caseId = UUID.fromString(event.getRouteParameters().get("caseId").orElse(""));
            RiskAndGapBundle bundle = riskAndGapService.getBundle(caseId);
            gapGrid.setItems(bundle.gapClosureItems());
            recGrid.setItems(bundle.recommendations());
        } catch (Exception ex) {
            Notification.show("Error loading gaps: " + ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }
}
