package com.bidready.ai.ui.views;

import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.bidder.domain.BidderType;
import com.bidready.ai.bidder.service.BidderDigitalTwinService;
import com.bidready.ai.bidder.web.BidderDtos.AddFinancialYearRequest;
import com.bidready.ai.bidder.web.BidderDtos.AddRegistrationRequest;
import com.bidready.ai.bidder.web.BidderDtos.BidderDigitalTwinDto;
import com.bidready.ai.bidder.web.BidderDtos.CreateBidderRequest;
import com.bidready.ai.bidder.web.BidderDtos.FinancialYearDto;
import com.bidready.ai.bidder.web.BidderDtos.RegistrationDto;
import com.bidready.ai.bidder.web.BidderDtos.UpdateDigitalTwinRequest;
import com.bidready.ai.common.ResourceNotFoundException;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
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

import java.util.UUID;

/**
 * Bidder Compliance Digital Twin view showing identity, registrations, and financial years.
 */
@Route(value = "bidder-profile/:bidderId?", layout = MainAppLayout.class)
@PageTitle("Bidder Digital Twin | BidReady AI")
@PermitAll
public class BidderProfileView extends VerticalLayout implements BeforeEnterObserver {

    private final BidderDigitalTwinService bidderService;
    private final AuthenticationContext authenticationContext;

    private final H2 header = new H2("Bidder Compliance Digital Twin");
    private final Paragraph emptyNotice = new Paragraph();
    private final Button initMyTwinBtn = new Button("Initialize My Organization's Digital Twin");

    private final TextField panField = new TextField("PAN (10 chars)");
    private final TextField gstinField = new TextField("GSTIN (15 chars)");
    private final TextField udyamField = new TextField("Udyam Registration No");
    private final TextField cinField = new TextField("CIN (if applicable)");
    private final TextField dpiitField = new TextField("DPIIT Startup No");
    private final TextField stateCodeField = new TextField("State Code");
    private final TextArea addressField = new TextArea("Registered Address");
    private final Checkbox mseBox = new Checkbox("MSE Registered");
    private final Checkbox startupBox = new Checkbox("DPIIT Startup");
    private final Checkbox miiBox = new Checkbox("Make in India Local Vendor");
    private final BigDecimalField localContentField = new BigDecimalField("Local Content (%)");
    private final IntegerField yearsOpField = new IntegerField("Years in Operation");
    private final Checkbox debarmentBox = new Checkbox("No Blacklisting / Debarment Declared");
    private final Button saveProfileBtn = new Button("Save Digital Twin");

    private final Grid<RegistrationDto> regGrid = new Grid<>(RegistrationDto.class, false);
    private final Grid<FinancialYearDto> finGrid = new Grid<>(FinancialYearDto.class, false);
    private final Button addRegBtn = new Button("Add Registration");
    private final Button addFinBtn = new Button("Add Financial Year");

    private final VerticalLayout contentContainer = new VerticalLayout();
    private BidderDigitalTwinDto currentTwin;
    private boolean canModify;

    public BidderProfileView(BidderDigitalTwinService bidderService, AuthenticationContext authenticationContext) {
        this.bidderService = bidderService;
        this.authenticationContext = authenticationContext;
        setSizeFull();
        setPadding(true);

        initMyTwinBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        initMyTwinBtn.addClickListener(e -> openInitializeTwinDialog());
        initMyTwinBtn.setVisible(false);

        FormLayout form = new FormLayout(panField, gstinField, udyamField, cinField, dpiitField,
                stateCodeField, localContentField, yearsOpField, addressField,
                mseBox, startupBox, miiBox, debarmentBox);
        saveProfileBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        saveProfileBtn.addClickListener(e -> saveProfile());

        regGrid.addColumn(RegistrationDto::registrationType).setHeader("Type").setAutoWidth(true);
        regGrid.addColumn(RegistrationDto::registrationNum).setHeader("Number").setAutoWidth(true);
        regGrid.addColumn(RegistrationDto::issuingAuthority).setHeader("Authority").setAutoWidth(true);
        regGrid.addColumn(RegistrationDto::expiryDate).setHeader("Expiry Date").setAutoWidth(true);
        regGrid.addColumn(RegistrationDto::verificationLabel).setHeader("Verification").setAutoWidth(true);
        regGrid.setHeight("220px");

        finGrid.addColumn(FinancialYearDto::financialYear).setHeader("FY").setAutoWidth(true);
        finGrid.addColumn(f -> "INR " + f.annualTurnoverInr().toPlainString()).setHeader("Turnover").setAutoWidth(true);
        finGrid.addColumn(f -> f.audited() ? "Yes" : "No").setHeader("Audited").setAutoWidth(true);
        finGrid.addColumn(f -> f.caCertified() ? "Yes" : "No").setHeader("CA Certified").setAutoWidth(true);
        finGrid.setHeight("220px");

        addRegBtn.addClickListener(e -> openAddRegistrationDialog());
        addFinBtn.addClickListener(e -> openAddFinancialDialog());

        contentContainer.setPadding(false);
        contentContainer.add(
                form,
                saveProfileBtn,
                new HorizontalLayout(new H3("Statutory Registrations"), addRegBtn),
                regGrid,
                new HorizontalLayout(new H3("Annual Financials"), addFinBtn),
                finGrid
        );

        add(header, emptyNotice, initMyTwinBtn, contentContainer);
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        var userOpt = authenticationContext.getAuthenticatedUser(BidReadyUserPrincipal.class);
        if (userOpt.isEmpty()) {
            return;
        }
        BidReadyUserPrincipal principal = userOpt.get();
        this.canModify = principal.hasRole(RoleName.BIDDER) || principal.hasRole(RoleName.SYSTEM_ADMIN);

        String idParam = event.getRouteParameters().get("bidderId").orElse("");
        try {
            if (!idParam.isBlank()) {
                this.currentTwin = bidderService.getDigitalTwin(UUID.fromString(idParam));
            } else {
                this.currentTwin = bidderService.getMyDigitalTwin();
            }
            populateView();
        } catch (ResourceNotFoundException notFound) {
            contentContainer.setVisible(false);
            emptyNotice.setText(notFound.getMessage());
            initMyTwinBtn.setVisible(principal.hasRole(RoleName.BIDDER));
        } catch (Exception ex) {
            contentContainer.setVisible(false);
            emptyNotice.setText("Access error: " + ex.getMessage());
        }
    }

    private void populateView() {
        emptyNotice.setText("Organization: " + currentTwin.organizationName() + " | Type: " + currentTwin.bidderType());
        initMyTwinBtn.setVisible(false);
        contentContainer.setVisible(true);
        header.setText(currentTwin.legalName() + " — Compliance Digital Twin");

        panField.setValue(nullSafe(currentTwin.panNormalized()));
        gstinField.setValue(nullSafe(currentTwin.gstinNormalized()));
        udyamField.setValue(nullSafe(currentTwin.udyamNumber()));
        cinField.setValue(nullSafe(currentTwin.cinNumber()));
        dpiitField.setValue(nullSafe(currentTwin.dpiitNumber()));
        stateCodeField.setValue(nullSafe(currentTwin.stateCode()));
        addressField.setValue(nullSafe(currentTwin.registeredAddress()));
        mseBox.setValue(currentTwin.isMse());
        startupBox.setValue(currentTwin.isStartup());
        miiBox.setValue(currentTwin.isMiiLocalVendor());
        localContentField.setValue(currentTwin.localContentPct());
        yearsOpField.setValue(currentTwin.yearsInOperation());
        debarmentBox.setValue(currentTwin.debarmentDeclared());

        saveProfileBtn.setVisible(canModify);
        addRegBtn.setVisible(canModify);
        addFinBtn.setVisible(canModify);

        regGrid.setItems(currentTwin.registrations());
        finGrid.setItems(currentTwin.financials());
    }

    private void saveProfile() {
        try {
            currentTwin = bidderService.updateDigitalTwin(currentTwin.bidderId(), new UpdateDigitalTwinRequest(
                    panField.getValue(), gstinField.getValue(), udyamField.getValue(),
                    cinField.getValue(), dpiitField.getValue(), addressField.getValue(),
                    stateCodeField.getValue(), mseBox.getValue(), startupBox.getValue(),
                    miiBox.getValue(), localContentField.getValue(), yearsOpField.getValue(),
                    debarmentBox.getValue()));
            populateView();
            Notification.show("Digital Twin saved").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        } catch (Exception ex) {
            Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    private void openInitializeTwinDialog() {
        var principal = authenticationContext.getAuthenticatedUser(BidReadyUserPrincipal.class).orElseThrow();
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Initialize Bidder Digital Twin");
        TextField legalName = new TextField("Legal Entity Name", principal.getOrganizationName(), "");
        TextField tradeName = new TextField("Trade Name (optional)");
        ComboBox<BidderType> typeBox = new ComboBox<>("Bidder Type");
        typeBox.setItems(BidderType.values());
        typeBox.setValue(BidderType.MSE_SMALL);

        dialog.add(new VerticalLayout(legalName, tradeName, typeBox));
        Button create = new Button("Initialize", e -> {
            try {
                currentTwin = bidderService.createBidder(new CreateBidderRequest(
                        principal.getOrganizationId(), legalName.getValue(), tradeName.getValue(), typeBox.getValue()));
                dialog.close();
                populateView();
                Notification.show("Digital Twin initialized").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        create.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(new Button("Cancel", e -> dialog.close()), create);
        dialog.open();
    }

    private void openAddRegistrationDialog() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Add Statutory Registration");
        TextField regType = new TextField("Type (e.g. GST, UDYAM, ISO_9001, BIS)");
        TextField regNum = new TextField("Registration / Certificate Number");
        TextField authority = new TextField("Issuing Authority");
        DatePicker issue = new DatePicker("Issue Date");
        DatePicker expiry = new DatePicker("Expiry Date");
        dialog.add(new VerticalLayout(regType, regNum, authority, issue, expiry));

        Button save = new Button("Save", e -> {
            try {
                bidderService.addRegistration(currentTwin.bidderId(), new AddRegistrationRequest(
                        regType.getValue(), regNum.getValue(), authority.getValue(), issue.getValue(), expiry.getValue()));
                currentTwin = bidderService.getDigitalTwin(currentTwin.bidderId());
                populateView();
                dialog.close();
                Notification.show("Registration added").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(new Button("Cancel", e -> dialog.close()), save);
        dialog.open();
    }

    private void openAddFinancialDialog() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Add Annual Financial Year");
        TextField fy = new TextField("Financial Year (YYYY-YYYY, e.g. 2024-2025)");
        BigDecimalField turnover = new BigDecimalField("Annual Turnover (INR)");
        BigDecimalField netWorth = new BigDecimalField("Net Worth (INR)");
        Checkbox audited = new Checkbox("Audited Balance Sheet");
        Checkbox caCert = new Checkbox("CA Certified Turnover");
        dialog.add(new VerticalLayout(fy, turnover, netWorth, audited, caCert));

        Button save = new Button("Save", e -> {
            try {
                bidderService.addFinancialYear(currentTwin.bidderId(), new AddFinancialYearRequest(
                        fy.getValue(), turnover.getValue(), netWorth.getValue(), audited.getValue(), caCert.getValue()));
                currentTwin = bidderService.getDigitalTwin(currentTwin.bidderId());
                populateView();
                dialog.close();
                Notification.show("Financial year recorded").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(new Button("Cancel", e -> dialog.close()), save);
        dialog.open();
    }

    private String nullSafe(String s) {
        return s != null ? s : "";
    }
}
