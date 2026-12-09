package com.bidready.ai.ui.views;

import com.bidready.ai.ai.service.AiDocumentExtractorService;
import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.document.service.DocumentProcessingService;
import com.bidready.ai.document.service.DocumentService;
import com.bidready.ai.document.web.DocumentDtos.DocumentDetailDto;
import com.bidready.ai.document.web.DocumentDtos.DocumentVersionDto;
import com.bidready.ai.document.web.DocumentDtos.ExtractedFieldDto;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.server.streams.DownloadResponse;
import com.vaadin.flow.server.streams.UploadHandler;
import com.vaadin.flow.spring.security.AuthenticationContext;
import jakarta.annotation.security.PermitAll;

import java.io.ByteArrayInputStream;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Shows document version history, SHA-256 integrity hashes, secure downloads, and extracted fields.
 */
@Route(value = "documents/:documentId", layout = MainAppLayout.class)
@PageTitle("Document Details | BidReady AI")
@PermitAll
public class DocumentDetailsView extends VerticalLayout implements BeforeEnterObserver {

    private final DocumentService documentService;
    private final DocumentProcessingService processingService;
    private final AiDocumentExtractorService aiExtractorService;
    private final boolean canUploadNewVersion;

    private final H2 heading = new H2();
    private final Paragraph meta = new Paragraph();
    private final Grid<DocumentVersionDto> versionGrid = new Grid<>(DocumentVersionDto.class, false);
    private final Grid<ExtractedFieldDto> fieldGrid = new Grid<>(ExtractedFieldDto.class, false);
    private final TextArea extractedTextArea = new TextArea("Extracted Page Text (PDFBox / Tess4J OCR)");
    private final Button extractBtn = new Button("Extract Text / Run OCR");
    private final Button extractFieldsBtn = new Button("Extract Structured Fields");
    private final Button newVersionBtn = new Button("Upload New Version");

    private UUID documentId;

    public DocumentDetailsView(
            DocumentService documentService,
            DocumentProcessingService processingService,
            AiDocumentExtractorService aiExtractorService,
            AuthenticationContext authenticationContext) {
        this.documentService = documentService;
        this.processingService = processingService;
        this.aiExtractorService = aiExtractorService;
        this.canUploadNewVersion = authenticationContext.getAuthenticatedUser(BidReadyUserPrincipal.class)
                .map(u -> u.hasRole(RoleName.BIDDER) || u.hasRole(RoleName.PROCUREMENT_OFFICER) || u.hasRole(RoleName.SYSTEM_ADMIN))
                .orElse(false);

        setSizeFull();
        setPadding(true);

        newVersionBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        newVersionBtn.addClickListener(e -> openNewVersionDialog());

        versionGrid.addColumn(v -> "v" + v.versionNumber()).setHeader("Ver").setAutoWidth(true);
        versionGrid.addColumn(DocumentVersionDto::originalFilename).setHeader("Filename").setAutoWidth(true);
        versionGrid.addColumn(DocumentVersionDto::mimeType).setHeader("MIME").setAutoWidth(true);
        versionGrid.addColumn(v -> v.fileSizeBytes() + " B").setHeader("Size").setAutoWidth(true);
        versionGrid.addColumn(v -> v.sha256Hash().substring(0, 16) + "...").setHeader("SHA-256").setAutoWidth(true);
        versionGrid.addColumn(DocumentVersionDto::processingStatus).setHeader("Status").setAutoWidth(true);
        versionGrid.addColumn(DocumentVersionDto::expiryDate).setHeader("Expiry").setAutoWidth(true);
        versionGrid.addComponentColumn(v -> {
            Anchor download = new Anchor(DownloadHandler.fromInputStream(event -> {
                var payload = documentService.downloadVersion(documentId, v.versionNumber());
                return new DownloadResponse(
                        new ByteArrayInputStream(payload.content()),
                        payload.originalFilename(),
                        payload.mimeType(),
                        payload.content().length);
            }), "Download");
            download.getElement().setAttribute("download", true);
            return download;
        }).setHeader("Secure Download");
        versionGrid.setHeight("240px");

        fieldGrid.addColumn(ExtractedFieldDto::fieldKey).setHeader("Field Key").setAutoWidth(true);
        fieldGrid.addColumn(ExtractedFieldDto::fieldValue).setHeader("Extracted Value").setFlexGrow(1);
        fieldGrid.addColumn(ExtractedFieldDto::pageNumber).setHeader("Page").setAutoWidth(true);
        fieldGrid.addColumn(ExtractedFieldDto::extractionMethod).setHeader("Method").setAutoWidth(true);
        fieldGrid.addColumn(ExtractedFieldDto::confidence).setHeader("Confidence").setAutoWidth(true);
        fieldGrid.addColumn(ExtractedFieldDto::verificationStatus).setHeader("Status").setAutoWidth(true);
        fieldGrid.setHeight("240px");

        HorizontalLayout headerBar = new HorizontalLayout(heading);
        extractBtn.addClickListener(e -> {
            try {
                var textDto = processingService.extractForDocument(documentId, null);
                reload();
                Notification.show("Extraction completed: " + textDto.extractionMethod()
                        + " (" + textDto.processingStatus() + ")").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        extractFieldsBtn.addClickListener(e -> {
            try {
                var summary = aiExtractorService.extractFields(documentId, null);
                reload();
                Notification.show("Extracted " + summary.fields().size() + " fields via " + summary.extractionMethod())
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        extractedTextArea.setWidthFull();
        extractedTextArea.setHeight("200px");
        extractedTextArea.setReadOnly(true);

        if (canUploadNewVersion) {
            headerBar.add(extractBtn, extractFieldsBtn, newVersionBtn);
        }
        add(headerBar, meta, new H3("Version History"), versionGrid, extractedTextArea,
                new H3("Extracted Fields (Latest Version)"), fieldGrid);
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        String idStr = event.getRouteParameters().get("documentId").orElse("");
        try {
            this.documentId = UUID.fromString(idStr);
            reload();
        } catch (Exception ex) {
            Notification.show("Document unavailable: " + ex.getMessage())
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    private void reload() {
        DocumentDetailDto detail = documentService.getDocumentDetail(documentId);
        heading.setText(detail.title());
        meta.setText("Type: " + detail.documentType()
                + " | Scope: " + detail.ownerScope()
                + " | Organization: " + detail.organizationName()
                + " | Current Version: v" + detail.currentVersion());
        versionGrid.setItems(detail.versions());
        fieldGrid.setItems(documentService.getExtractedFields(documentId, null));
        var textDto = processingService.getExtractedText(documentId, null);
        extractedTextArea.setValue(textDto.extractedFullText() != null ? textDto.extractedFullText() : "(Not yet extracted)");
    }

    private void openNewVersionDialog() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Upload New Document Version");

        DatePicker issueDate = new DatePicker("Issue Date (optional)");
        DatePicker expiryDate = new DatePicker("Expiry Date (optional)");
        TextField fyField = new TextField("Financial Year (optional)");
        AtomicReference<String> fileName = new AtomicReference<>();
        AtomicReference<byte[]> fileBytes = new AtomicReference<>();

        Upload upload = new Upload(UploadHandler.inMemory((metadata, data) -> {
            fileName.set(metadata.fileName());
            fileBytes.set(data);
        }));
        upload.setAcceptedFileTypes("application/pdf", "image/png", "image/jpeg");
        upload.setMaxFiles(1);

        dialog.add(new VerticalLayout(new HorizontalLayout(issueDate, expiryDate), fyField, upload));
        Button save = new Button("Upload Version", e -> {
            if (fileBytes.get() == null) {
                Notification.show("Select a file first").addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            try {
                documentService.uploadNewVersion(
                        documentId, fileName.get(), fileBytes.get(),
                        issueDate.getValue(), expiryDate.getValue(),
                        fyField.isEmpty() ? null : fyField.getValue());
                dialog.close();
                reload();
                Notification.show("New version stored").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(new Button("Cancel", e -> dialog.close()), save);
        dialog.open();
    }
}
