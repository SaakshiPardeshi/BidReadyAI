package com.bidready.ai.ui.views;

import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.integration.domain.IntegrationMode;
import com.bidready.ai.integration.service.IntegrationRegistryService;
import com.bidready.ai.integration.service.IntegrationRegistryService.IntegrationConfigDto;
import com.bidready.ai.integration.service.IntegrationRegistryService.IntegrationLogDto;
import com.bidready.ai.integration.service.IntegrationRegistryService.RunVerificationRequest;
import com.bidready.ai.integration.service.IntegrationRegistryService.UpdateConfigRequest;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.spring.security.AuthenticationContext;
import jakarta.annotation.security.RolesAllowed;

/**
 * Layer-3 External Verification Registry & Integration Sandbox UI covering all 14 connectors
 * with honest DEMO_SIMULATED / NOT_INTEGRATED / UNAVAILABLE provenance labels and live execution logs.
 */
@Route(value = "integrations", layout = MainAppLayout.class)
@PageTitle("Integrations | BidReady AI")
@RolesAllowed({"SYSTEM_ADMIN", "PROCUREMENT_OFFICER", "VERIFICATION_ANALYST", "AUDITOR"})
public class IntegrationsView extends VerticalLayout {

    private final IntegrationRegistryService registryService;
    private final boolean isAdmin;
    private final boolean canExecute;

    private final Grid<IntegrationConfigDto> configGrid = new Grid<>(IntegrationConfigDto.class, false);
    private final Grid<IntegrationLogDto> logGrid = new Grid<>(IntegrationLogDto.class, false);

    public IntegrationsView(
            IntegrationRegistryService registryService,
            AuthenticationContext authenticationContext) {
        this.registryService = registryService;
        var principal = authenticationContext.getAuthenticatedUser(BidReadyUserPrincipal.class);
        this.isAdmin = principal.map(u -> u.hasRole(RoleName.SYSTEM_ADMIN)).orElse(false);
        this.canExecute = principal.map(u ->
                u.hasRole(RoleName.SYSTEM_ADMIN) || u.hasRole(RoleName.PROCUREMENT_OFFICER) || u.hasRole(RoleName.VERIFICATION_ANALYST))
                .orElse(false);

        setSizeFull();
        setPadding(true);

        Div notice = new Div();
        notice.setText("Integrity Notice: Connectors in DEMO_SIMULATED mode perform format & sandbox verification checks only and never claim LIVE_VERIFIED government portal status.");
        notice.setWidthFull();
        notice.getStyle()
                .set("padding", "0.65rem 1rem")
                .set("background", "#eff6ff")
                .set("border", "1px solid #3b82f6")
                .set("border-radius", "6px")
                .set("color", "#1e3a8a");

        configGrid.addColumn(IntegrationConfigDto::providerCode).setHeader("Provider").setAutoWidth(true);
        configGrid.addColumn(IntegrationConfigDto::displayName).setHeader("Display Name").setFlexGrow(1);
        configGrid.addColumn(IntegrationConfigDto::mode).setHeader("Mode").setAutoWidth(true);
        configGrid.addColumn(IntegrationConfigDto::timeoutMs).setHeader("Timeout (ms)").setAutoWidth(true);
        configGrid.addColumn(IntegrationConfigDto::maxRetries).setHeader("Retries").setAutoWidth(true);
        configGrid.addColumn(IntegrationConfigDto::rateLimitRpm).setHeader("Rate/min").setAutoWidth(true);
        configGrid.addComponentColumn(cfg -> {
            Button testBtn = new Button("Verify", e -> openVerifyDialog(cfg));
            testBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_SMALL);
            testBtn.setVisible(canExecute);

            Button editBtn = new Button("Configure", e -> openEditDialog(cfg));
            editBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);
            editBtn.setVisible(isAdmin);
            return new HorizontalLayout(testBtn, editBtn);
        }).setHeader("Actions").setAutoWidth(true);
        configGrid.setHeight("320px");

        logGrid.addColumn(IntegrationLogDto::executedAt).setHeader("Executed At").setAutoWidth(true);
        logGrid.addColumn(IntegrationLogDto::providerCode).setHeader("Provider").setAutoWidth(true);
        logGrid.addColumn(IntegrationLogDto::verificationLabel).setHeader("Label").setAutoWidth(true);
        logGrid.addColumn(l -> l.success() ? "PASS" : "FAIL").setHeader("Outcome").setAutoWidth(true);
        logGrid.addColumn(IntegrationLogDto::httpStatus).setHeader("HTTP").setAutoWidth(true);
        logGrid.addColumn(IntegrationLogDto::latencyMs).setHeader("Latency (ms)").setAutoWidth(true);
        logGrid.addColumn(IntegrationLogDto::requestSummary).setHeader("Request").setFlexGrow(1);
        logGrid.addColumn(IntegrationLogDto::errorMessage).setHeader("Note / Error").setFlexGrow(1);
        logGrid.setSizeFull();

        add(new H2("External Verification Registry (Layer 3)"), notice, configGrid,
                new H3("Recent Connector Execution Logs"), logGrid);
        refresh();
    }

    private void refresh() {
        configGrid.setItems(registryService.listConfigs());
        logGrid.setItems(registryService.listLogs(null));
    }

    private void openVerifyDialog(IntegrationConfigDto cfg) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Execute Check: " + cfg.displayName());
        TextField idField = new TextField("Identifier (e.g. PAN / GSTIN / Udyam / Reg No)");
        idField.setWidthFull();
        TextField legalName = new TextField("Legal Entity Name");
        legalName.setWidthFull();
        d.add(new VerticalLayout(idField, legalName));
        d.getFooter().add(new Button("Run Check", e -> {
            var res = registryService.runVerification(cfg.providerCode(),
                    new RunVerificationRequest(null, idField.getValue(), legalName.getValue(), null));
            d.close();
            refresh();
            Notification notif = Notification.show("[" + res.verificationLabel() + "] " + res.summary());
            notif.addThemeVariants(res.verified() ? NotificationVariant.LUMO_SUCCESS : NotificationVariant.LUMO_CONTRAST);
        }));
        d.open();
    }

    private void openEditDialog(IntegrationConfigDto cfg) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Configure " + cfg.providerCode());
        ComboBox<IntegrationMode> modeBox = new ComboBox<>("Mode");
        modeBox.setItems(IntegrationMode.values());
        modeBox.setValue(cfg.mode());
        TextField urlField = new TextField("Endpoint URL (optional)");
        urlField.setValue(cfg.endpointUrl() != null ? cfg.endpointUrl() : "");
        IntegerField timeoutField = new IntegerField("Timeout (ms)");
        timeoutField.setValue(cfg.timeoutMs());
        IntegerField retriesField = new IntegerField("Max Retries");
        retriesField.setValue(cfg.maxRetries());
        IntegerField rpmField = new IntegerField("Rate Limit (RPM)");
        rpmField.setValue(cfg.rateLimitRpm());
        d.add(new VerticalLayout(modeBox, urlField, timeoutField, retriesField, rpmField));
        d.getFooter().add(new Button("Save", e -> {
            registryService.updateConfig(cfg.providerCode(), new UpdateConfigRequest(
                    modeBox.getValue(), urlField.getValue(),
                    timeoutField.getValue(), retriesField.getValue(), rpmField.getValue()));
            d.close();
            refresh();
            Notification.show("Saved configuration for " + cfg.providerCode())
                    .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        }));
        d.open();
    }
}
