package com.bidready.ai.ui.views;

import com.bidready.ai.auth.domain.OrganizationType;
import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.auth.service.UserAdminService;
import com.bidready.ai.auth.web.AuthDtos.OrganizationDto;
import com.bidready.ai.bidder.domain.BidderType;
import com.bidready.ai.bidder.service.BidderDigitalTwinService;
import com.bidready.ai.bidder.web.BidderDtos.BidderSummaryDto;
import com.bidready.ai.bidder.web.BidderDtos.CreateBidderRequest;
import com.bidready.ai.ui.layout.MainAppLayout;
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
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.spring.security.AuthenticationContext;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/**
 * Bidder Directory view for Procurement Officers, Analysts, Auditors, and Admins.
 */
@Route(value = "bidders", layout = MainAppLayout.class)
@PageTitle("Bidders | BidReady AI")
@RolesAllowed({"SYSTEM_ADMIN", "PROCUREMENT_OFFICER", "VERIFICATION_ANALYST", "AUDITOR"})
public class BidderManagementView extends VerticalLayout {

    private final BidderDigitalTwinService bidderService;
    private final UserAdminService userAdminService;
    private final boolean isAdmin;
    private final Grid<BidderSummaryDto> grid = new Grid<>(BidderSummaryDto.class, false);
    private final TextField searchField = new TextField();

    public BidderManagementView(
            BidderDigitalTwinService bidderService,
            UserAdminService userAdminService,
            AuthenticationContext authenticationContext) {
        this.bidderService = bidderService;
        this.userAdminService = userAdminService;
        this.isAdmin = authenticationContext.getAuthenticatedUser(BidReadyUserPrincipal.class)
                .map(u -> u.hasRole(RoleName.SYSTEM_ADMIN))
                .orElse(false);

        setSizeFull();
        setPadding(true);

        searchField.setPlaceholder("Search bidder legal or trade name...");
        searchField.setClearButtonVisible(true);
        Button searchBtn = new Button("Search", e -> refreshGrid());
        HorizontalLayout toolbar = new HorizontalLayout(searchField, searchBtn);
        toolbar.setWidthFull();
        toolbar.expand(searchField);

        if (isAdmin) {
            Button createBtn = new Button("Register Bidder Profile", e -> openCreateDialog());
            createBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
            toolbar.add(createBtn);
        }

        grid.addColumn(BidderSummaryDto::legalName).setHeader("Legal Name").setFlexGrow(1);
        grid.addColumn(BidderSummaryDto::bidderType).setHeader("Type").setAutoWidth(true);
        grid.addColumn(BidderSummaryDto::panNormalized).setHeader("PAN").setAutoWidth(true);
        grid.addColumn(BidderSummaryDto::gstinNormalized).setHeader("GSTIN").setAutoWidth(true);
        grid.addColumn(b -> b.isMse() ? "Yes" : "No").setHeader("MSE").setAutoWidth(true);
        grid.addComponentColumn(b -> new Button("Open Twin",
                e -> UI.getCurrent().navigate("bidder-profile/" + b.id()))).setHeader("Actions");
        grid.setSizeFull();

        add(new H2("Registered Bidders"), toolbar, grid);
        refreshGrid();
    }

    private void refreshGrid() {
        var page = bidderService.listBidders(searchField.getValue(), PageRequest.of(0, 50, Sort.by("legalName")));
        grid.setItems(page.getContent());
    }

    private void openCreateDialog() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Register Bidder Digital Twin");
        ComboBox<OrganizationDto> orgBox = new ComboBox<>("Bidder Organization");
        orgBox.setItems(userAdminService.listOrganizations().stream()
                .filter(o -> o.orgType() == OrganizationType.BIDDER_ORG)
                .toList());
        orgBox.setItemLabelGenerator(OrganizationDto::name);
        orgBox.setWidthFull();

        TextField legalName = new TextField("Legal Name");
        legalName.setWidthFull();
        TextField tradeName = new TextField("Trade Name");
        tradeName.setWidthFull();
        ComboBox<BidderType> typeBox = new ComboBox<>("Bidder Type");
        typeBox.setItems(BidderType.values());
        typeBox.setWidthFull();

        dialog.add(new VerticalLayout(orgBox, legalName, tradeName, typeBox));
        Button save = new Button("Create", e -> {
            if (orgBox.getValue() == null || legalName.isEmpty() || typeBox.getValue() == null) {
                Notification.show("Organization, legal name, and bidder type are required.")
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            try {
                bidderService.createBidder(new CreateBidderRequest(
                        orgBox.getValue().id(), legalName.getValue(), tradeName.getValue(), typeBox.getValue()));
                dialog.close();
                refreshGrid();
                Notification.show("Bidder Digital Twin created").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(new Button("Cancel", e -> dialog.close()), save);
        dialog.open();
    }
}
