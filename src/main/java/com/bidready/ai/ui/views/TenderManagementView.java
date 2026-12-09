package com.bidready.ai.ui.views;

import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.tender.domain.ProcurementCategory;
import com.bidready.ai.tender.service.TenderService;
import com.bidready.ai.tender.web.TenderDtos.CreateTenderRequest;
import com.bidready.ai.tender.web.TenderDtos.TenderSummaryDto;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.datetimepicker.DateTimePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.BigDecimalField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.spring.security.AuthenticationContext;
import jakarta.annotation.security.PermitAll;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.time.ZoneOffset;

/**
 * Tender Management view with search, category filter, creation dialog, and detail navigation.
 */
@Route(value = "tenders", layout = MainAppLayout.class)
@PageTitle("Tenders | BidReady AI")
@PermitAll
public class TenderManagementView extends VerticalLayout {

    private final TenderService tenderService;
    private final boolean canManageTenders;
    private final Grid<TenderSummaryDto> grid = new Grid<>(TenderSummaryDto.class, false);
    private final TextField searchField = new TextField();
    private final ComboBox<ProcurementCategory> categoryFilter = new ComboBox<>();

    public TenderManagementView(TenderService tenderService, AuthenticationContext authenticationContext) {
        this.tenderService = tenderService;
        this.canManageTenders = authenticationContext.getAuthenticatedUser(BidReadyUserPrincipal.class)
                .map(u -> u.hasRole(RoleName.PROCUREMENT_OFFICER) || u.hasRole(RoleName.SYSTEM_ADMIN))
                .orElse(false);

        setSizeFull();
        setPadding(true);

        searchField.setPlaceholder("Search reference or title...");
        searchField.setClearButtonVisible(true);

        categoryFilter.setPlaceholder("All Categories");
        categoryFilter.setItems(ProcurementCategory.values());
        categoryFilter.setClearButtonVisible(true);

        Button searchBtn = new Button("Filter", e -> refreshGrid());
        HorizontalLayout toolbar = new HorizontalLayout(searchField, categoryFilter, searchBtn);
        toolbar.setWidthFull();
        toolbar.expand(searchField);

        if (canManageTenders) {
            Button createBtn = new Button("Create Tender", e -> openCreateDialog());
            createBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
            toolbar.add(createBtn);
        }

        configureGrid();
        add(new H2("Tender Management"), toolbar, grid);
        refreshGrid();
    }

    private void configureGrid() {
        grid.addColumn(TenderSummaryDto::tenderReferenceNo).setHeader("Reference No").setAutoWidth(true);
        grid.addColumn(TenderSummaryDto::title).setHeader("Title").setFlexGrow(1);
        grid.addColumn(TenderSummaryDto::procurementCategory).setHeader("Category").setAutoWidth(true);
        grid.addColumn(t -> t.estimatedValueInr() != null ? "INR " + t.estimatedValueInr().toPlainString() : "-")
                .setHeader("Est. Value").setAutoWidth(true);
        grid.addColumn(TenderSummaryDto::status).setHeader("Status").setAutoWidth(true);
        grid.addComponentColumn(tender -> {
            Button openBtn = new Button("Open", e -> UI.getCurrent().navigate("tenders/" + tender.id()));
            openBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);
            return openBtn;
        }).setHeader("Actions");
        grid.setSizeFull();
    }

    private void refreshGrid() {
        var page = tenderService.searchTenders(
                searchField.getValue(),
                categoryFilter.getValue(),
                PageRequest.of(0, 50, Sort.by("createdAt").descending()));
        grid.setItems(page.getContent());
    }

    private void openCreateDialog() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Create New Tender");

        TextField refNo = new TextField("Tender Reference No");
        refNo.setWidthFull();
        TextField title = new TextField("Tender Title");
        title.setWidthFull();
        TextField department = new TextField("Department / PSU");
        department.setWidthFull();
        ComboBox<ProcurementCategory> category = new ComboBox<>("Procurement Category");
        category.setItems(ProcurementCategory.values());
        category.setWidthFull();
        BigDecimalField estValue = new BigDecimalField("Estimated Value (INR)");
        estValue.setWidthFull();
        DateTimePicker deadline = new DateTimePicker("Submission Deadline (UTC)");
        deadline.setWidthFull();
        Checkbox mseExemption = new Checkbox("MSE Turnover/Experience Exemption Allowed");
        Checkbox startupExemption = new Checkbox("Startup Exemption Allowed");
        Checkbox miiApplicable = new Checkbox("Make in India Preference Applicable");

        VerticalLayout form = new VerticalLayout(refNo, title, department, category, estValue,
                deadline, mseExemption, startupExemption, miiApplicable);
        form.setPadding(false);

        Button save = new Button("Create", e -> {
            if (refNo.isEmpty() || title.isEmpty() || category.getValue() == null) {
                Notification.show("Reference number, title, and category are required.")
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            try {
                var detail = tenderService.createTender(new CreateTenderRequest(
                        refNo.getValue(),
                        title.getValue(),
                        department.getValue(),
                        category.getValue(),
                        estValue.getValue(),
                        deadline.getValue() != null ? deadline.getValue().toInstant(ZoneOffset.UTC) : null,
                        mseExemption.getValue(),
                        startupExemption.getValue(),
                        miiApplicable.getValue()));
                dialog.close();
                refreshGrid();
                Notification.show("Tender " + detail.tenderReferenceNo() + " created (v1)")
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Button cancel = new Button("Cancel", e -> dialog.close());
        dialog.add(form);
        dialog.getFooter().add(cancel, save);
        dialog.open();
    }
}
