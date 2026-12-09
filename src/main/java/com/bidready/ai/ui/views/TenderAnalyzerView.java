package com.bidready.ai.ui.views;

import com.bidready.ai.ai.service.AiTenderAnalyzerService;
import com.bidready.ai.document.domain.OwnerScope;
import com.bidready.ai.document.service.DocumentService;
import com.bidready.ai.document.web.DocumentDtos.DocumentSummaryDto;
import com.bidready.ai.tender.service.TenderService;
import com.bidready.ai.tender.web.TenderDtos.RequirementDto;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.streams.UploadHandler;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.data.domain.PageRequest;

import java.util.UUID;

/**
 * Tender Analyzer view: upload a Tender PDF (or pick an existing vault doc), run PDFBox/OCR + AI
 * extraction, inspect grounding warnings, and jump to the Human Requirement Review queue.
 */
@Route(value = "tenders/:tenderId/analyze", layout = MainAppLayout.class)
@PageTitle("Tender Analyzer | BidReady AI")
@RolesAllowed({"PROCUREMENT_OFFICER", "SYSTEM_ADMIN"})
public class TenderAnalyzerView extends VerticalLayout implements BeforeEnterObserver {

    private final TenderService tenderService;
    private final DocumentService documentService;
    private final AiTenderAnalyzerService analyzerService;

    private final H2 heading = new H2("AI Tender Analyzer");
    private final Paragraph statusInfo = new Paragraph();
    private final ComboBox<DocumentSummaryDto> existingDocBox = new ComboBox<>("Or Select Uploaded Tender PDF");
    private final Grid<RequirementDto> previewGrid = new Grid<>(RequirementDto.class, false);
    private final Button openReviewQueueBtn = new Button("Go to Human Requirement Review Queue");

    private UUID tenderId;

    public TenderAnalyzerView(
            TenderService tenderService,
            DocumentService documentService,
            AiTenderAnalyzerService analyzerService) {
        this.tenderService = tenderService;
        this.documentService = documentService;
        this.analyzerService = analyzerService;

        setSizeFull();
        setPadding(true);

        existingDocBox.setItemLabelGenerator(d -> d.title() + " (v" + d.currentVersion() + ")");
        existingDocBox.setWidth("360px");

        Button analyzeSelectedBtn = new Button("Analyze Selected Document", e -> {
            if (existingDocBox.getValue() == null) {
                Notification.show("Select a document first").addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            runAnalysis(existingDocBox.getValue().id());
        });
        analyzeSelectedBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        Upload upload = new Upload(UploadHandler.inMemory((metadata, data) -> {
            try {
                var uploaded = documentService.uploadNewDocument(
                        "TENDER_PDF",
                        "Tender PDF - " + metadata.fileName(),
                        OwnerScope.TENDER_DOC,
                        metadata.fileName(),
                        data,
                        null, null, null);
                getUI().ifPresent(ui -> ui.access(() -> runAnalysis(uploaded.id())));
            } catch (Exception ex) {
                getUI().ifPresent(ui -> ui.access(() ->
                        Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR)));
            }
        }));
        upload.setAcceptedFileTypes("application/pdf");
        upload.setMaxFiles(1);

        openReviewQueueBtn.addClickListener(e -> UI.getCurrent().navigate("tenders/" + tenderId + "/requirements"));

        previewGrid.addColumn(RequirementDto::requirementCode).setHeader("Code").setAutoWidth(true);
        previewGrid.addColumn(RequirementDto::title).setHeader("Title").setFlexGrow(1);
        previewGrid.addColumn(RequirementDto::pageNumber).setHeader("Page").setAutoWidth(true);
        previewGrid.addColumn(RequirementDto::category).setHeader("Category").setAutoWidth(true);
        previewGrid.addColumn(RequirementDto::criticality).setHeader("Criticality").setAutoWidth(true);
        previewGrid.addColumn(RequirementDto::reviewStatus).setHeader("Review Status").setAutoWidth(true);
        previewGrid.setSizeFull();

        add(heading, statusInfo, upload, new HorizontalLayout(existingDocBox, analyzeSelectedBtn, openReviewQueueBtn), previewGrid);
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        try {
            this.tenderId = UUID.fromString(event.getRouteParameters().get("tenderId").orElse(""));
            var detail = tenderService.getTenderDetail(tenderId);
            heading.setText("AI Tender Analyzer — " + detail.tenderReferenceNo());
            existingDocBox.setItems(documentService.searchDocuments("TENDER_PDF", null, PageRequest.of(0, 50)).getContent());
            previewGrid.setItems(tenderService.getActiveRequirements(tenderId));
        } catch (Exception ex) {
            Notification.show("Error loading tender: " + ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    private void runAnalysis(UUID documentId) {
        try {
            var summary = analyzerService.analyzeTenderWithDocument(tenderId, documentId);
            statusInfo.setText("Mode: " + summary.extractionMode()
                    + " | Extracted: " + summary.extractedCount()
                    + " requirements | RAG chunks indexed: " + summary.ragChunksIndexed()
                    + (summary.warnings().isEmpty() ? "" : " | Notes: " + String.join("; ", summary.warnings())));
            previewGrid.setItems(tenderService.getActiveRequirements(tenderId));
            Notification.show("Extracted " + summary.extractedCount() + " requirements into review queue")
                    .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        } catch (Exception ex) {
            Notification.show("Analysis failed: " + ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }
}
