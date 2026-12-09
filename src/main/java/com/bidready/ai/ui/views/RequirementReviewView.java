package com.bidready.ai.ui.views;

import com.bidready.ai.tender.domain.RequirementCategory;
import com.bidready.ai.tender.domain.RequirementCriticality;
import com.bidready.ai.tender.domain.RequirementReviewStatus;
import com.bidready.ai.tender.domain.ReviewAction;
import com.bidready.ai.tender.service.RequirementReviewService;
import com.bidready.ai.tender.service.RequirementReviewService.ReviewRequirementCommand;
import com.bidready.ai.tender.service.TenderService;
import com.bidready.ai.tender.web.TenderDtos.RequirementDto;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.BigDecimalField;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;

import java.util.List;
import java.util.UUID;

/**
 * Human Requirement Review Gate UI: Officers approve, edit, or reject AI-extracted requirements.
 */
@Route(value = "tenders/:tenderId/requirements", layout = MainAppLayout.class)
@PageTitle("Requirement Review | BidReady AI")
@RolesAllowed({"PROCUREMENT_OFFICER", "SYSTEM_ADMIN"})
public class RequirementReviewView extends VerticalLayout implements BeforeEnterObserver {

    private final TenderService tenderService;
    private final RequirementReviewService reviewService;

    private final H2 heading = new H2("Human Requirement Review Queue");
    private final ComboBox<RequirementReviewStatus> statusFilter = new ComboBox<>("Filter by Status");
    private final Grid<RequirementDto> grid = new Grid<>(RequirementDto.class, false);
    private UUID tenderId;

    public RequirementReviewView(TenderService tenderService, RequirementReviewService reviewService) {
        this.tenderService = tenderService;
        this.reviewService = reviewService;
        setSizeFull();
        setPadding(true);

        statusFilter.setItems(RequirementReviewStatus.values());
        statusFilter.setClearButtonVisible(true);
        statusFilter.addValueChangeListener(e -> refreshGrid());

        grid.addColumn(RequirementDto::requirementCode).setHeader("Code").setAutoWidth(true);
        grid.addColumn(RequirementDto::title).setHeader("Title").setAutoWidth(true);
        grid.addColumn(RequirementDto::originalClause).setHeader("Source Clause").setFlexGrow(1);
        grid.addColumn(RequirementDto::pageNumber).setHeader("Pg").setAutoWidth(true);
        grid.addColumn(RequirementDto::criticality).setHeader("Criticality").setAutoWidth(true);
        grid.addColumn(RequirementDto::extractionConfidence).setHeader("Conf").setAutoWidth(true);
        grid.addColumn(RequirementDto::reviewStatus).setHeader("Review Status").setAutoWidth(true);
        grid.addComponentColumn(req -> {
            Button approve = new Button("Approve", e -> quickAction(req.id(), ReviewAction.APPROVED, "Officer approved"));
            approve.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_SUCCESS);
            Button edit = new Button("Edit", e -> openEditDialog(req));
            edit.addThemeVariants(ButtonVariant.LUMO_SMALL);
            Button reject = new Button("Reject", e -> quickAction(req.id(), ReviewAction.REJECTED, "Rejected by officer"));
            reject.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR);
            return new HorizontalLayout(approve, edit, reject);
        }).setHeader("Actions").setAutoWidth(true);
        grid.setSizeFull();

        add(heading, statusFilter, grid);
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        try {
            this.tenderId = UUID.fromString(event.getRouteParameters().get("tenderId").orElse(""));
            var detail = tenderService.getTenderDetail(tenderId);
            heading.setText("Requirement Review — " + detail.tenderReferenceNo());
            refreshGrid();
        } catch (Exception ex) {
            Notification.show("Unable to load requirements: " + ex.getMessage())
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    private void refreshGrid() {
        if (tenderId == null) {
            return;
        }
        List<RequirementDto> all = tenderService.getActiveRequirements(tenderId);
        if (statusFilter.getValue() != null) {
            all = all.stream().filter(r -> r.reviewStatus() == statusFilter.getValue()).toList();
        }
        grid.setItems(all);
    }

    private void quickAction(UUID requirementId, ReviewAction action, String comment) {
        try {
            reviewService.reviewRequirement(requirementId, new ReviewRequirementCommand(
                    action, null, null, null, null, null, null, null, null, comment));
            refreshGrid();
            Notification.show("Requirement " + action.name().toLowerCase())
                    .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        } catch (Exception ex) {
            Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    private void openEditDialog(RequirementDto req) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Edit & Approve Requirement " + req.requirementCode());

        TextField title = new TextField("Title", req.title(), "");
        TextArea desc = new TextArea("Description", req.description(), "");
        ComboBox<RequirementCategory> cat = new ComboBox<>("Category", RequirementCategory.values());
        cat.setValue(req.category());
        ComboBox<RequirementCriticality> crit = new ComboBox<>("Criticality", RequirementCriticality.values());
        crit.setValue(req.criticality());
        TextField ruleCode = new TextField("Rule Code", req.ruleCode() != null ? req.ruleCode() : "", "");
        BigDecimalField threshold = new BigDecimalField("Numeric Threshold");
        threshold.setValue(req.thresholdNumeric());
        TextField unit = new TextField("Unit", req.thresholdUnit() != null ? req.thresholdUnit() : "", "");
        TextField docType = new TextField("Required Doc Type", req.requiredDocType() != null ? req.requiredDocType() : "", "");
        TextArea comment = new TextArea("Review Comment");

        VerticalLayout form = new VerticalLayout(title, desc, cat, crit, ruleCode, threshold, unit, docType, comment);
        form.setWidth("480px");
        dialog.add(form);

        Button save = new Button("Save & Approve", e -> {
            reviewService.reviewRequirement(req.id(), new ReviewRequirementCommand(
                    ReviewAction.EDITED, title.getValue(), desc.getValue(), cat.getValue(), crit.getValue(),
                    ruleCode.getValue(), threshold.getValue(), unit.getValue(), docType.getValue(), comment.getValue()));
            dialog.close();
            refreshGrid();
            Notification.show("Requirement updated and approved").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(new Button("Cancel", e -> dialog.close()), save);
        dialog.open();
    }
}
