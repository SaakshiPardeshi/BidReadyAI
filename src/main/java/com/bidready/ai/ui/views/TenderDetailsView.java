package com.bidready.ai.ui.views;

import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.tender.domain.RequirementCategory;
import com.bidready.ai.tender.domain.RequirementCriticality;
import com.bidready.ai.tender.domain.TenderStatus;
import com.bidready.ai.tender.service.TenderService;
import com.bidready.ai.tender.web.TenderDtos.AddManualRequirementRequest;
import com.bidready.ai.tender.web.TenderDtos.CreateVersionRequest;
import com.bidready.ai.tender.web.TenderDtos.RequirementDto;
import com.bidready.ai.tender.web.TenderDtos.TenderDetailDto;
import com.bidready.ai.tender.web.TenderDtos.TenderVersionDto;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.datetimepicker.DateTimePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.BigDecimalField;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.spring.security.AuthenticationContext;
import jakarta.annotation.security.PermitAll;

import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Displays tender metadata, corrigendum versions, and requirements for a specific tender.
 */
@Route(value = "tenders/:tenderId", layout = MainAppLayout.class)
@PageTitle("Tender Details | BidReady AI")
@PermitAll
public class TenderDetailsView extends VerticalLayout implements BeforeEnterObserver {

    private final TenderService tenderService;
    private final boolean canEdit;

    private final H2 titleHeading = new H2();
    private final Paragraph metaSummary = new Paragraph();
    private final ComboBox<TenderVersionDto> versionSelector = new ComboBox<>("Tender Version");
    private final Grid<RequirementDto> reqGrid = new Grid<>(RequirementDto.class, false);
    private final Button publishBtn = new Button("Publish Tender");
    private final Button addVersionBtn = new Button("New Corrigendum Version");
    private final Button addReqBtn = new Button("Add Manual Requirement");

    private UUID tenderId;
    private TenderDetailDto currentDetail;

    public TenderDetailsView(TenderService tenderService, AuthenticationContext authenticationContext) {
        this.tenderService = tenderService;
        this.canEdit = authenticationContext.getAuthenticatedUser(BidReadyUserPrincipal.class)
                .map(u -> u.hasRole(RoleName.PROCUREMENT_OFFICER) || u.hasRole(RoleName.SYSTEM_ADMIN))
                .orElse(false);

        setSizeFull();
        setPadding(true);

        versionSelector.setItemLabelGenerator(v -> "v" + v.versionNumber() + (v.active() ? " (Active)" : ""));
        versionSelector.addValueChangeListener(e -> {
            if (e.getValue() != null) {
                loadRequirements(e.getValue().id());
            }
        });

        publishBtn.addThemeVariants(ButtonVariant.LUMO_SUCCESS);
        publishBtn.addClickListener(e -> {
            tenderService.publishTender(tenderId);
            Notification.show("Tender published to bidders").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            reload();
        });

        addVersionBtn.addClickListener(e -> openNewVersionDialog());
        addReqBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        addReqBtn.addClickListener(e -> openAddRequirementDialog());

        Button analyzeBtn = new Button("Analyze Tender PDF",
                e -> com.vaadin.flow.component.UI.getCurrent().navigate("tenders/" + tenderId + "/analyze"));
        Button reviewBtn = new Button("Review Requirements",
                e -> com.vaadin.flow.component.UI.getCurrent().navigate("tenders/" + tenderId + "/requirements"));

        HorizontalLayout controls = new HorizontalLayout(versionSelector);
        controls.setDefaultVerticalComponentAlignment(Alignment.END);
        if (canEdit) {
            controls.add(analyzeBtn, reviewBtn, addReqBtn, addVersionBtn, publishBtn);
        }

        reqGrid.addColumn(RequirementDto::requirementCode).setHeader("Code").setAutoWidth(true);
        reqGrid.addColumn(RequirementDto::title).setHeader("Title").setFlexGrow(1);
        reqGrid.addColumn(RequirementDto::category).setHeader("Category").setAutoWidth(true);
        reqGrid.addColumn(RequirementDto::criticality).setHeader("Criticality").setAutoWidth(true);
        reqGrid.addColumn(RequirementDto::ruleCode).setHeader("Rule Code").setAutoWidth(true);
        reqGrid.addColumn(RequirementDto::reviewStatus).setHeader("Review Status").setAutoWidth(true);
        reqGrid.setSizeFull();

        add(titleHeading, metaSummary, controls, new H3("Tender Requirements"), reqGrid);
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        String idParam = event.getRouteParameters().get("tenderId").orElse("");
        try {
            this.tenderId = UUID.fromString(idParam);
            reload();
        } catch (Exception ex) {
            Notification.show("Invalid or inaccessible tender: " + ex.getMessage())
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    private void reload() {
        this.currentDetail = tenderService.getTenderDetail(tenderId);
        titleHeading.setText(currentDetail.tenderReferenceNo() + " — " + currentDetail.title());
        metaSummary.setText("Org: " + currentDetail.procuringOrgName()
                + " | Category: " + currentDetail.procurementCategory()
                + " | Status: " + currentDetail.status());
        publishBtn.setVisible(canEdit && currentDetail.status() != TenderStatus.PUBLISHED);

        versionSelector.setItems(currentDetail.versions());
        currentDetail.versions().stream()
                .filter(TenderVersionDto::active)
                .findFirst()
                .ifPresent(versionSelector::setValue);
    }

    private void loadRequirements(UUID versionId) {
        reqGrid.setItems(tenderService.getRequirementsByVersion(versionId));
    }

    private void openNewVersionDialog() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Create Corrigendum Version");
        DateTimePicker deadline = new DateTimePicker("New Submission Deadline (UTC)");
        Checkbox mse = new Checkbox("MSE Exemption Allowed");
        Checkbox startup = new Checkbox("Startup Exemption Allowed");
        Checkbox mii = new Checkbox("MII Preference Applicable");
        TextArea summary = new TextArea("Change Summary");
        summary.setWidthFull();

        dialog.add(new VerticalLayout(deadline, mse, startup, mii, summary));
        Button save = new Button("Create Version", e -> {
            if (summary.isEmpty()) {
                Notification.show("Change summary is required").addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            tenderService.createCorrigendumVersion(tenderId, new CreateVersionRequest(
                    deadline.getValue() != null ? deadline.getValue().toInstant(ZoneOffset.UTC) : null,
                    mse.getValue(), startup.getValue(), mii.getValue(), summary.getValue()));
            dialog.close();
            reload();
            Notification.show("New tender version created").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(new Button("Cancel", e -> dialog.close()), save);
        dialog.open();
    }

    private void openAddRequirementDialog() {
        TenderVersionDto activeVersion = versionSelector.getValue();
        if (activeVersion == null) {
            return;
        }
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Add Manual Requirement (v" + activeVersion.versionNumber() + ")");

        TextField code = new TextField("Requirement Code (e.g. REQ-FIN-01)");
        TextField title = new TextField("Title");
        TextArea description = new TextArea("Description");
        TextArea clause = new TextArea("Original Tender Clause");
        TextField clauseRef = new TextField("Clause Ref (e.g. Sec 3.2)");
        IntegerField pageNo = new IntegerField("Page Number");
        ComboBox<RequirementCategory> category = new ComboBox<>("Category");
        category.setItems(RequirementCategory.values());
        ComboBox<RequirementCriticality> criticality = new ComboBox<>("Criticality");
        criticality.setItems(RequirementCriticality.values());
        TextField ruleCode = new TextField("Rule Code (e.g. RULE_TURNOVER_THRESHOLD)");
        BigDecimalField threshold = new BigDecimalField("Numeric Threshold (optional)");
        TextField unit = new TextField("Unit (e.g. INR, YEARS, PCT)");
        TextField requiredDoc = new TextField("Required Document Type (e.g. GST_CERT)");

        VerticalLayout form = new VerticalLayout(code, title, description, clause, clauseRef, pageNo,
                category, criticality, ruleCode, threshold, unit, requiredDoc);
        form.setWidth("480px");
        dialog.add(form);

        Button save = new Button("Add Requirement", e -> {
            if (code.isEmpty() || title.isEmpty() || description.isEmpty() || clause.isEmpty()
                    || category.getValue() == null || criticality.getValue() == null) {
                Notification.show("Code, title, description, clause, category, and criticality are required.")
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            try {
                tenderService.addManualRequirement(activeVersion.id(), new AddManualRequirementRequest(
                        code.getValue(), title.getValue(), description.getValue(), clause.getValue(),
                        clauseRef.getValue(), pageNo.getValue(), category.getValue(), criticality.getValue(),
                        ruleCode.getValue(), threshold.getValue(), unit.getValue(), requiredDoc.getValue()));
                dialog.close();
                loadRequirements(activeVersion.id());
                Notification.show("Requirement added").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(new Button("Cancel", e -> dialog.close()), save);
        dialog.open();
    }
}
