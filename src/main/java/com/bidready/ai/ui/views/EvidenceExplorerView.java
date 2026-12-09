package com.bidready.ai.ui.views;

import com.bidready.ai.audit.service.EvidenceLineageService;
import com.bidready.ai.audit.service.EvidenceLineageService.EvidenceLineageDto;
import com.bidready.ai.ui.components.SvgChartBuilder;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.PermitAll;

import java.util.List;
import java.util.UUID;

/**
 * End-to-End Evidence Lineage Explorer with a visual SVG traceability graph from
 * Tender Clauses -> Rules -> Results -> Vault Document Versions & Extracted Fields.
 */
@Route(value = "cases/:caseId/lineage", layout = MainAppLayout.class)
@PageTitle("Evidence Lineage | BidReady AI")
@PermitAll
public class EvidenceExplorerView extends VerticalLayout implements BeforeEnterObserver {

    private final EvidenceLineageService lineageService;
    private final Div graphContainer = new Div();
    private final Grid<EvidenceLineageDto> grid = new Grid<>(EvidenceLineageDto.class, false);

    public EvidenceExplorerView(EvidenceLineageService lineageService) {
        this.lineageService = lineageService;
        setSizeFull();
        setPadding(true);

        graphContainer.setWidthFull();

        grid.addColumn(EvidenceLineageDto::requirementCode).setHeader("Requirement").setAutoWidth(true);
        grid.addColumn(EvidenceLineageDto::clauseReference).setHeader("Clause Ref").setAutoWidth(true);
        grid.addColumn(EvidenceLineageDto::ruleCode).setHeader("Rule").setAutoWidth(true);
        grid.addColumn(EvidenceLineageDto::resultStatus).setHeader("Result").setAutoWidth(true);
        grid.addColumn(EvidenceLineageDto::documentType).setHeader("Document Type").setAutoWidth(true);
        grid.addColumn(l -> l.documentVersionNumber() != null ? "v" + l.documentVersionNumber() : "-")
                .setHeader("Doc Ver").setAutoWidth(true);
        grid.addColumn(l -> l.extractedFieldKey() != null
                ? l.extractedFieldKey() + " = " + l.extractedFieldValue()
                        + (l.pageNumber() != null ? " (p." + l.pageNumber() + ")" : "")
                : "-").setHeader("Extracted Field").setFlexGrow(1);
        grid.addColumn(EvidenceLineageDto::sourceLabel).setHeader("Source Label").setAutoWidth(true);
        grid.addColumn(EvidenceLineageDto::summaryNote).setHeader("Lineage Trace").setFlexGrow(1);
        grid.setSizeFull();

        add(new H2("Evidence Lineage Explorer"),
                new Paragraph("Full traceability from tender clause and deterministic rule down to vault document SHA-256 and page-cited extracted fields."),
                graphContainer,
                grid);
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        try {
            UUID caseId = UUID.fromString(event.getRouteParameters().get("caseId").orElse(""));
            List<EvidenceLineageDto> items = lineageService.getLineageForCase(caseId);
            graphContainer.removeAll();
            graphContainer.add(SvgChartBuilder.evidenceLineageGraph(items));
            grid.setItems(items);
        } catch (Exception ex) {
            Notification.show("Unable to load evidence lineage: " + ex.getMessage())
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }
}
