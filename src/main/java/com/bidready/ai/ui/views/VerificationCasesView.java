package com.bidready.ai.ui.views;

import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.bidder.service.BidderDigitalTwinService;
import com.bidready.ai.bidder.web.BidderDtos.BidderSummaryDto;
import com.bidready.ai.tender.service.TenderService;
import com.bidready.ai.tender.web.TenderDtos.TenderSummaryDto;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.bidready.ai.verification.domain.CaseMode;
import com.bidready.ai.verification.service.VerificationCaseService;
import com.bidready.ai.verification.web.VerificationDtos.CaseSummaryDto;
import com.bidready.ai.verification.web.VerificationDtos.CreateCaseRequest;
import com.vaadin.flow.component.UI;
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
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.spring.security.AuthenticationContext;
import jakarta.annotation.security.PermitAll;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/**
 * Lists official verification cases and bidder readiness simulations, with case creation.
 */
@Route(value = "cases", layout = MainAppLayout.class)
@PageTitle("Verification Cases | BidReady AI")
@PermitAll
public class VerificationCasesView extends VerticalLayout {

    private final VerificationCaseService caseService;
    private final TenderService tenderService;
    private final BidderDigitalTwinService bidderService;
    private final boolean isBidderOnly;
    private final Grid<CaseSummaryDto> grid = new Grid<>(CaseSummaryDto.class, false);

    public VerificationCasesView(
            VerificationCaseService caseService,
            TenderService tenderService,
            BidderDigitalTwinService bidderService,
            AuthenticationContext authenticationContext) {
        this.caseService = caseService;
        this.tenderService = tenderService;
        this.bidderService = bidderService;
        this.isBidderOnly = authenticationContext.getAuthenticatedUser(BidReadyUserPrincipal.class)
                .map(u -> u.hasRole(RoleName.BIDDER))
                .orElse(false);

        setSizeFull();
        setPadding(true);

        Button newCaseBtn = new Button(
                isBidderOnly ? "New Readiness Simulation" : "New Verification Case",
                e -> openCreateCaseDialog());
        newCaseBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        HorizontalLayout header = new HorizontalLayout(new H2("Verification Cases & Readiness Simulations"), newCaseBtn);
        header.setWidthFull();
        header.expand(header.getComponentAt(0));

        grid.addColumn(CaseSummaryDto::caseCode).setHeader("Case Code").setAutoWidth(true);
        grid.addColumn(CaseSummaryDto::tenderReferenceNo).setHeader("Tender Ref").setAutoWidth(true);
        grid.addColumn(CaseSummaryDto::bidderLegalName).setHeader("Bidder").setFlexGrow(1);
        grid.addColumn(CaseSummaryDto::caseMode).setHeader("Mode").setAutoWidth(true);
        grid.addColumn(CaseSummaryDto::status).setHeader("Status").setAutoWidth(true);
        grid.addColumn(c -> c.overallScore() != null ? c.overallScore() + "%" : "-")
                .setHeader("Score").setAutoWidth(true);
        grid.addColumn(c -> c.hasCriticalBlocker() ? "BLOCKED" : "OK")
                .setHeader("Critical Gate").setAutoWidth(true);
        grid.addComponentColumn(c -> {
            Button comp = new Button("Compliance",
                    e -> UI.getCurrent().navigate("cases/" + c.id() + "/compliance"));
            Button ws = new Button("Workspace",
                    e -> UI.getCurrent().navigate("cases/" + c.id() + "/workspace"));
            ws.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
            return new HorizontalLayout(ws, comp);
        }).setHeader("Actions").setAutoWidth(true);
        grid.setSizeFull();

        add(header, grid);
        refreshGrid();
    }

    private void refreshGrid() {
        grid.setItems(caseService.listCases(PageRequest.of(0, 50, Sort.by("createdAt").descending())).getContent());
    }

    private void openCreateCaseDialog() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(isBidderOnly ? "Start Tender Readiness Simulation" : "Create Verification Case");

        ComboBox<TenderSummaryDto> tenderBox = new ComboBox<>("Tender");
        tenderBox.setItems(tenderService.searchTenders(null, null, PageRequest.of(0, 50)).getContent());
        tenderBox.setItemLabelGenerator(t -> t.tenderReferenceNo() + " — " + t.title());
        tenderBox.setWidthFull();

        ComboBox<BidderSummaryDto> bidderBox = new ComboBox<>("Bidder");
        bidderBox.setItems(bidderService.listBidders(null, PageRequest.of(0, 50)).getContent());
        bidderBox.setItemLabelGenerator(BidderSummaryDto::legalName);
        bidderBox.setWidthFull();
        if (isBidderOnly && !bidderBox.getListDataView().getItems().toList().isEmpty()) {
            bidderBox.setValue(bidderBox.getListDataView().getItems().findFirst().orElse(null));
        }

        dialog.add(new VerticalLayout(tenderBox, bidderBox));
        Button create = new Button("Create", e -> {
            if (tenderBox.getValue() == null) {
                Notification.show("Select a tender first").addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            try {
                var created = caseService.createCase(new CreateCaseRequest(
                        tenderBox.getValue().id(),
                        bidderBox.getValue() != null ? bidderBox.getValue().id() : null,
                        isBidderOnly ? CaseMode.SIMULATION : CaseMode.OFFICIAL));
                dialog.close();
                refreshGrid();
                Notification.show("Case " + created.caseCode() + " created")
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        create.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(new Button("Cancel", e -> dialog.close()), create);
        dialog.open();
    }
}
