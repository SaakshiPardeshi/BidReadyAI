package com.bidready.ai.ui.views;

import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.auth.security.TotpMfaService;
import com.bidready.ai.config.OcrProperties;
import com.bidready.ai.config.StorageProperties;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.spring.security.AuthenticationContext;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.beans.factory.annotation.Value;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Displays runtime platform configuration, AI/RAG configuration status (without leaking keys),
 * OCR tessdata readiness, storage paths, and non-autonomous procurement governance policy.
 */
@Route(value = "settings", layout = MainAppLayout.class)
@PageTitle("Settings | BidReady AI")
@RolesAllowed({"SYSTEM_ADMIN", "PROCUREMENT_OFFICER", "AUDITOR"})
public class SettingsView extends VerticalLayout {

    public SettingsView(
            StorageProperties storageProperties,
            OcrProperties ocrProperties,
            AuthenticationContext authenticationContext,
            TotpMfaService totpMfaService,
            @Value("${spring.ai.openai.base-url:https://api.openai.com}") String aiBaseUrl,
            @Value("${spring.ai.openai.api-key:placeholder-not-configured}") String aiApiKey,
            @Value("${spring.ai.openai.chat.options.model:gpt-4o-mini}") String chatModel,
            @Value("${spring.ai.vectorstore.pgvector.dimensions:1536}") int embeddingDims,
            @Value("${bidready.security.auth-rate-limit-per-minute:30}") int rateLimitPerMinute,
            @Value("${bidready.security.clamav-host:}") String clamavHost) {
        setSizeFull();
        setPadding(true);

        boolean liveAiConfigured = aiApiKey != null && !aiApiKey.isBlank()
                && !aiApiKey.contains("placeholder") && !aiApiKey.contains("replace-with");

        Div policy = new Div();
        policy.setText("Governance Policy: AI extraction and RAG Copilot operate purely in decision-support mode with mandatory human review gates. No autonomous bidder disqualification is permitted.");
        policy.setWidthFull();
        policy.getStyle().set("padding", "0.75rem 1rem").set("background", "#f0fdf4")
                .set("border", "1px solid #22c55e").set("border-radius", "6px").set("color", "#14532d");

        Grid<ConfigRow> grid = new Grid<>(ConfigRow.class, false);
        grid.addColumn(ConfigRow::setting).setHeader("Component / Setting").setAutoWidth(true);
        grid.addColumn(ConfigRow::value).setHeader("Effective Runtime Value").setFlexGrow(1);
        grid.addColumn(ConfigRow::status).setHeader("Status").setAutoWidth(true);

        Path vaultPath = Path.of(storageProperties.getRootDir()).toAbsolutePath().normalize();
        grid.setItems(List.of(
                new ConfigRow("Java Runtime", System.getProperty("java.version"), "ACTIVE"),
                new ConfigRow("Secure Vault Root", vaultPath.toString(), Files.exists(vaultPath) ? "READY" : "INITIALIZING"),
                new ConfigRow("Max Upload Size", (storageProperties.getMaxFileSizeBytes() / (1024 * 1024)) + " MB", "ENFORCED"),
                new ConfigRow("OCR Settings / Tessdata", ocrProperties.getDpi() + " DPI (" + ocrProperties.getTessdataPath() + ")", "AUTO_BOOTSTRAP"),
                new ConfigRow("Cloud AI Endpoint", aiBaseUrl + " [" + chatModel + "]",
                        liveAiConfigured ? "LIVE_CONFIGURED" : "OFFLINE_FALLBACK_ACTIVE"),
                new ConfigRow("Vector Store (PostgreSQL pgvector)", "vector_store (" + embeddingDims + "-dim HNSW cosine)", "READY"),
                new ConfigRow("Layer-3 External Registries", "14 connectors (GEM, UDYAM, GSTN, PAN, MCA21, DPIIT, ...)", "DEMO_SIMULATED_DEFAULT"),
                new ConfigRow("Auth Rate Limiting", rateLimitPerMinute + " POST attempts / min per client IP", "ENFORCED"),
                new ConfigRow("PostgreSQL Row-Level Security (RLS)", "Tenant isolation on bidders, bidder_profiles, documents, verification_cases", "ENFORCED"),
                new ConfigRow("Upload Malware Hook",
                        (clamavHost == null || clamavHost.isBlank())
                                ? "Signature Scanner (EICAR, MZ/ELF, PDF Active Content)"
                                : "Signature + ClamAV (" + clamavHost + ")",
                        "ACTIVE"),
                new ConfigRow("Production Guard (application-prod.yml)", "Strict JWT_SECRET, DB_PASSWORD, and no passwordless email login", "ACTIVE")
        ));
        grid.setSizeFull();

        VerticalLayout mfaSection = buildMfaSection(authenticationContext, totpMfaService);

        add(new H2("Platform Configuration & Diagnostics"),
                new Paragraph("Environment-driven configuration status (secrets are masked)."),
                policy,
                mfaSection,
                grid);
    }

    private VerticalLayout buildMfaSection(AuthenticationContext authenticationContext, TotpMfaService totpMfaService) {
        VerticalLayout card = new VerticalLayout();
        card.setWidthFull();
        card.setPadding(true);
        card.setSpacing(true);
        card.getStyle().set("border", "1px solid var(--lumo-contrast-15pct)")
                .set("border-radius", "8px")
                .set("background", "var(--lumo-base-color)");

        H3 title = new H3("Account Security — TOTP Multi-Factor Authentication (MFA)");
        title.getStyle().set("margin", "0");

        BidReadyUserPrincipal principal = authenticationContext.getAuthenticatedUser(BidReadyUserPrincipal.class).orElse(null);
        if (principal == null) {
            card.add(title, new Paragraph("Sign in to manage TOTP Multi-Factor Authentication."));
            return card;
        }

        Span statusBadge = new Span(principal.isMfaEnabled() ? "MFA ENABLED" : "MFA DISABLED");
        statusBadge.getStyle().set("font-size", "0.75rem").set("font-weight", "700")
                .set("padding", "0.2rem 0.55rem").set("border-radius", "999px")
                .set("background", principal.isMfaEnabled() ? "#dcfce7" : "#fef3c7")
                .set("color", principal.isMfaEnabled() ? "#166534" : "#92400e");

        Div secretBox = new Div();
        secretBox.setVisible(false);
        secretBox.getStyle().set("padding", "0.65rem 0.85rem").set("border-radius", "6px")
                .set("background", "#f8fafc").set("border", "1px solid #cbd5e1")
                .set("font-family", "monospace").set("font-size", "0.82rem").set("word-break", "break-all");

        TextField otpField = new TextField("6-digit Authenticator Code");
        otpField.setPlaceholder("123456");
        otpField.setMaxLength(8);

        Button generateBtn = new Button("Set Up TOTP Secret");
        Button enableBtn = new Button("Verify & Enable MFA");
        enableBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Button disableBtn = new Button("Disable MFA");
        disableBtn.addThemeVariants(ButtonVariant.LUMO_ERROR);

        boolean enabled = principal.isMfaEnabled();
        generateBtn.setVisible(!enabled);
        enableBtn.setVisible(false);
        disableBtn.setVisible(enabled);
        otpField.setVisible(enabled);

        generateBtn.addClickListener(e -> {
            TotpMfaService.MfaSetupPayload payload = totpMfaService.initiateSetup(principal.getUserId());
            secretBox.setText("Add this key to Google Authenticator / 1Password: " + payload.secret()
                    + "  |  URI: " + payload.otpAuthUri());
            secretBox.setVisible(true);
            otpField.setVisible(true);
            enableBtn.setVisible(true);
        });

        enableBtn.addClickListener(e -> {
            try {
                totpMfaService.enableMfa(principal.getUserId(), otpField.getValue());
                statusBadge.setText("MFA ENABLED");
                statusBadge.getStyle().set("background", "#dcfce7").set("color", "#166534");
                secretBox.setVisible(false);
                generateBtn.setVisible(false);
                enableBtn.setVisible(false);
                disableBtn.setVisible(true);
                otpField.clear();
                Notification.show("TOTP MFA enabled for " + principal.getUsername())
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage() != null ? ex.getMessage() : "Invalid OTP code")
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });

        disableBtn.addClickListener(e -> {
            try {
                totpMfaService.disableMfa(principal.getUserId(), otpField.getValue());
                statusBadge.setText("MFA DISABLED");
                statusBadge.getStyle().set("background", "#fef3c7").set("color", "#92400e");
                generateBtn.setVisible(true);
                disableBtn.setVisible(false);
                otpField.setVisible(false);
                otpField.clear();
                Notification.show("TOTP MFA disabled for " + principal.getUsername())
                        .addThemeVariants(NotificationVariant.LUMO_CONTRAST);
            } catch (Exception ex) {
                Notification.show(ex.getMessage() != null ? ex.getMessage() : "Enter current 6-digit OTP to disable MFA")
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });

        HorizontalLayout controls = new HorizontalLayout(generateBtn, otpField, enableBtn, disableBtn);
        controls.setAlignItems(Alignment.END);

        card.add(new HorizontalLayout(title, statusBadge), secretBox, controls);
        return card;
    }

    public record ConfigRow(String setting, String value, String status) {
    }
}
