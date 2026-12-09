package com.bidready.ai.ui.views;

import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.document.domain.OwnerScope;
import com.bidready.ai.document.service.DocumentService;
import com.bidready.ai.document.web.DocumentDtos.DocumentSummaryDto;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.streams.UploadHandler;
import com.vaadin.flow.spring.security.AuthenticationContext;
import jakarta.annotation.security.PermitAll;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Secure Document Vault view with search, type filter, validated upload dialog, and navigation.
 */
@Route(value = "documents", layout = MainAppLayout.class)
@PageTitle("Document Vault | BidReady AI")
@PermitAll
public class DocumentVaultView extends VerticalLayout {

    private static final List<String> DOC_TYPES = List.of(
            "PAN_CARD", "GST_CERT", "UDYAM_CERT", "TURNOVER_CERT", "FINANCIAL_STATEMENT",
            "WORK_ORDER", "OEM_AUTH", "MII_DECLARATION", "ISO_CERT", "BIS_CERT",
            "NON_BLACKLISTING_DECL", "TENDER_PDF", "OTHER"
    );

    private final DocumentService documentService;
    private final boolean canUpload;
    private final boolean canUploadTenderDoc;
    private final Grid<DocumentSummaryDto> grid = new Grid<>(DocumentSummaryDto.class, false);
    private final TextField searchField = new TextField();
    private final ComboBox<String> typeFilter = new ComboBox<>();

    public DocumentVaultView(DocumentService documentService, AuthenticationContext authenticationContext) {
        this.documentService = documentService;
        var user = authenticationContext.getAuthenticatedUser(BidReadyUserPrincipal.class).orElse(null);
        this.canUpload = user != null && (user.hasRole(RoleName.BIDDER)
                || user.hasRole(RoleName.PROCUREMENT_OFFICER) || user.hasRole(RoleName.SYSTEM_ADMIN));
        this.canUploadTenderDoc = user != null
                && (user.hasRole(RoleName.PROCUREMENT_OFFICER) || user.hasRole(RoleName.SYSTEM_ADMIN));

        setSizeFull();
        setPadding(true);

        searchField.setPlaceholder("Search document title...");
        searchField.setClearButtonVisible(true);
        typeFilter.setPlaceholder("All Document Types");
        typeFilter.setItems(DOC_TYPES);
        typeFilter.setClearButtonVisible(true);

        Button filterBtn = new Button("Search", e -> refreshGrid());
        HorizontalLayout toolbar = new HorizontalLayout(searchField, typeFilter, filterBtn);
        toolbar.setWidthFull();
        toolbar.expand(searchField);

        if (canUpload) {
            Button uploadBtn = new Button("Upload Document", e -> openUploadDialog());
            uploadBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
            toolbar.add(uploadBtn);
        }

        grid.addColumn(DocumentSummaryDto::title).setHeader("Title").setFlexGrow(1);
        grid.addColumn(DocumentSummaryDto::documentType).setHeader("Type").setAutoWidth(true);
        grid.addColumn(DocumentSummaryDto::ownerScope).setHeader("Scope").setAutoWidth(true);
        grid.addColumn(DocumentSummaryDto::organizationName).setHeader("Organization").setAutoWidth(true);
        grid.addColumn(d -> "v" + d.currentVersion()).setHeader("Latest Ver").setAutoWidth(true);
        grid.addComponentColumn(doc -> new Button("Details",
                e -> UI.getCurrent().navigate("documents/" + doc.id()))).setHeader("Actions");
        grid.setSizeFull();

        add(new H2("Secure Document Vault"), toolbar, grid);
        refreshGrid();
    }

    private void refreshGrid() {
        var page = documentService.searchDocuments(
                typeFilter.getValue(),
                searchField.getValue(),
                PageRequest.of(0, 50, Sort.by("updatedAt").descending()));
        grid.setItems(page.getContent());
    }

    private void openUploadDialog() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Upload Document to Secure Vault");

        TextField titleField = new TextField("Document Title");
        titleField.setWidthFull();
        ComboBox<String> docTypeBox = new ComboBox<>("Document Type");
        docTypeBox.setItems(DOC_TYPES);
        docTypeBox.setWidthFull();
        ComboBox<OwnerScope> scopeBox = new ComboBox<>("Vault Scope");
        scopeBox.setItems(canUploadTenderDoc
                ? List.of(OwnerScope.BIDDER_VAULT, OwnerScope.TENDER_DOC)
                : List.of(OwnerScope.BIDDER_VAULT));
        scopeBox.setValue(OwnerScope.BIDDER_VAULT);
        scopeBox.setWidthFull();

        DatePicker issueDate = new DatePicker("Issue Date (optional)");
        DatePicker expiryDate = new DatePicker("Expiry Date (optional)");
        TextField fyField = new TextField("Financial Year (e.g. 2024-2025, optional)");
        fyField.setWidthFull();

        AtomicReference<String> uploadedName = new AtomicReference<>();
        AtomicReference<byte[]> uploadedBytes = new AtomicReference<>();

        Upload upload = new Upload(UploadHandler.inMemory((metadata, data) -> {
            uploadedName.set(metadata.fileName());
            uploadedBytes.set(data);
        }));
        upload.setAcceptedFileTypes("application/pdf", "image/png", "image/jpeg");
        upload.setMaxFiles(1);
        upload.setMaxFileSize(25 * 1024 * 1024);

        VerticalLayout form = new VerticalLayout(titleField, docTypeBox, scopeBox,
                new HorizontalLayout(issueDate, expiryDate), fyField, upload);
        form.setWidth("480px");
        dialog.add(form);

        Button save = new Button("Store in Vault", e -> {
            if (titleField.isEmpty() || docTypeBox.getValue() == null || uploadedBytes.get() == null) {
                Notification.show("Title, document type, and a selected file are required.")
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            try {
                documentService.uploadNewDocument(
                        docTypeBox.getValue(),
                        titleField.getValue(),
                        scopeBox.getValue(),
                        uploadedName.get(),
                        uploadedBytes.get(),
                        issueDate.getValue(),
                        expiryDate.getValue(),
                        fyField.isEmpty() ? null : fyField.getValue());
                dialog.close();
                refreshGrid();
                Notification.show("Document stored securely with SHA-256 checksum")
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(new Button("Cancel", e -> dialog.close()), save);
        dialog.open();
    }
}
