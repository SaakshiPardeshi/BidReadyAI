package com.bidready.ai.ui.views;

import com.bidready.ai.auth.security.VaadinAuthSessionHelper;
import com.vaadin.flow.component.Key;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Hr;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.EmailField;
import com.vaadin.flow.component.textfield.PasswordField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.router.RouterLink;
import com.vaadin.flow.server.auth.AnonymousAllowed;
import com.vaadin.flow.spring.security.AuthenticationContext;
import org.springframework.security.access.AccessDeniedException;
import tools.jackson.databind.ObjectMapper;

import java.util.Arrays;
import java.util.List;

/**
 * Centered Login view with EAGER field syncing (fixing Enter-key and trimmed-email submissions),
 * one-click direct login from browser-saved emails via "Login with Email", and a "Register" link.
 */
@Route("login")
@PageTitle("Sign In | BidReady AI")
@AnonymousAllowed
public class LoginView extends VerticalLayout implements BeforeEnterObserver {

    private final VaadinAuthSessionHelper sessionHelper;
    private final AuthenticationContext authenticationContext;
    private final ObjectMapper objectMapper;

    private final EmailField emailField = new EmailField("Email");
    private final PasswordField passwordField = new PasswordField("Password");
    private final Div errorBanner = new Div();

    public LoginView(
            VaadinAuthSessionHelper sessionHelper,
            AuthenticationContext authenticationContext,
            ObjectMapper objectMapper) {
        this.sessionHelper = sessionHelper;
        this.authenticationContext = authenticationContext;
        this.objectMapper = objectMapper;

        setWidthFull();
        setMinHeight("100vh");
        setAlignItems(Alignment.CENTER);
        setJustifyContentMode(JustifyContentMode.CENTER);
        getStyle().set("background", "var(--lumo-contrast-5pct)").set("overflow-y", "auto");

        H1 brand = new H1("BidReady AI");
        brand.getStyle().set("margin", "0 0 0.25rem 0").set("font-size", "2rem");
        Paragraph subtitle = new Paragraph("Procurement Compliance, Document Verification & Decision-Support Platform");
        subtitle.getStyle().set("color", "var(--lumo-secondary-text-color)")
                .set("margin", "0 0 1.25rem 0")
                .set("text-align", "center");

        Div card = new Div();
        card.getStyle()
                .set("background", "#ffffff")
                .set("padding", "1.75rem")
                .set("border", "1px solid var(--lumo-contrast-10pct)")
                .set("border-radius", "12px")
                .set("box-shadow", "0 6px 24px rgba(15, 23, 42, 0.06)")
                .set("width", "100%")
                .set("max-width", "400px")
                .set("box-sizing", "border-box");

        H2 heading = new H2("Sign in");
        heading.getStyle().set("margin", "0 0 0.5rem 0").set("font-size", "1.35rem");

        errorBanner.setVisible(false);
        errorBanner.getStyle()
                .set("padding", "0.6rem 0.85rem")
                .set("background", "#fef2f2")
                .set("border", "1px solid #ef4444")
                .set("border-radius", "6px")
                .set("color", "#991b1b")
                .set("font-size", "0.85rem")
                .set("width", "100%")
                .set("box-sizing", "border-box");

        emailField.setWidthFull();
        emailField.setPlaceholder("you@company.com");
        emailField.setRequiredIndicatorVisible(true);
        emailField.setValueChangeMode(ValueChangeMode.EAGER);
        emailField.getElement().setAttribute("autocomplete", "email");
        emailField.addKeyDownListener(Key.ENTER, e -> passwordField.focus());

        passwordField.setWidthFull();
        passwordField.setRequiredIndicatorVisible(true);
        passwordField.setValueChangeMode(ValueChangeMode.EAGER);
        passwordField.getElement().setAttribute("autocomplete", "current-password");
        passwordField.addKeyDownListener(Key.ENTER, e -> performLogin());

        Button loginBtn = new Button("Login", e -> performLogin());
        loginBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        loginBtn.setWidthFull();
        loginBtn.getStyle().set("margin-top", "0.5rem");

        HorizontalLayout orDivider = new HorizontalLayout();
        orDivider.setWidthFull();
        orDivider.setAlignItems(FlexComponent.Alignment.CENTER);
        orDivider.getStyle().set("margin", "0.6rem 0");
        Hr leftRule = new Hr();
        leftRule.getStyle().set("flex", "1").set("margin", "0");
        Span orText = new Span("or");
        orText.getStyle().set("font-size", "0.82rem").set("color", "var(--lumo-secondary-text-color)")
                .set("padding", "0 0.5rem");
        Hr rightRule = new Hr();
        rightRule.getStyle().set("flex", "1").set("margin", "0");
        orDivider.add(leftRule, orText, rightRule);

        Button emailChooserBtn = new Button("Login with Email", VaadinIcon.ENVELOPE_O.create(),
                e -> loadBrowserSavedAccounts());
        emailChooserBtn.setWidthFull();

        HorizontalLayout registerRow = new HorizontalLayout();
        registerRow.setWidthFull();
        registerRow.setJustifyContentMode(FlexComponent.JustifyContentMode.CENTER);
        registerRow.setAlignItems(FlexComponent.Alignment.CENTER);
        registerRow.setSpacing(false);
        registerRow.getStyle().set("margin-top", "1rem").set("font-size", "0.875rem");

        Span prompt = new Span("New user? ");
        prompt.getStyle().set("color", "var(--lumo-secondary-text-color)").set("margin-right", "0.35rem");
        RouterLink registerLink = new RouterLink("Register", RegisterView.class);
        registerLink.getStyle().set("font-weight", "600").set("color", "var(--lumo-primary-text-color)")
                .set("text-decoration", "underline").set("cursor", "pointer");
        registerRow.add(prompt, registerLink);

        VerticalLayout cardBody = new VerticalLayout(
                heading, errorBanner, emailField, passwordField, loginBtn, orDivider, emailChooserBtn, registerRow);
        cardBody.setPadding(false);
        cardBody.setSpacing(true);
        card.add(cardBody);

        add(brand, subtitle, card);
    }

    private void performLogin() {
        errorBanner.setVisible(false);
        String trimmedEmail = emailField.getValue() != null ? emailField.getValue().trim() : "";
        if (!trimmedEmail.equals(emailField.getValue())) {
            emailField.setValue(trimmedEmail);
        }
        String rawPassword = passwordField.getValue() != null ? passwordField.getValue() : "";
        if (trimmedEmail.isEmpty() || emailField.isInvalid() || rawPassword.isEmpty()) {
            errorBanner.setText("Please enter a valid email and password.");
            errorBanner.setVisible(true);
            return;
        }
        try {
            sessionHelper.authenticateAndRedirectToDashboard(trimmedEmail, rawPassword);
        } catch (VaadinAuthSessionHelper.MfaRequiredException ex) {
            openMfaVerificationDialog(trimmedEmail, rawPassword);
        } catch (AccessDeniedException ex) {
            errorBanner.setText(ex.getMessage());
            errorBanner.setVisible(true);
        } catch (Exception ex) {
            errorBanner.setText("Invalid email or password. Try again or pick an account via 'Login with Email'.");
            errorBanner.setVisible(true);
        }
    }

    private void openMfaVerificationDialog(String email, String rawPassword) {
        Dialog mfaDialog = new Dialog();
        mfaDialog.setHeaderTitle("Two-Factor Authentication");
        mfaDialog.setWidth("380px");
        mfaDialog.setCloseOnOutsideClick(false);

        Paragraph desc = new Paragraph("Enter the 6-digit code from your authenticator app for " + email + ":");
        desc.getStyle().set("margin", "0 0 0.5rem 0").set("font-size", "0.9rem");

        TextField otpField = new TextField("Authenticator Code");
        otpField.setPlaceholder("123456");
        otpField.setMaxLength(8);
        otpField.setWidthFull();
        otpField.setValueChangeMode(ValueChangeMode.EAGER);
        otpField.focus();

        Div mfaError = new Div();
        mfaError.setVisible(false);
        mfaError.getStyle().set("color", "#991b1b").set("font-size", "0.85rem");

        Button verifyBtn = new Button("Verify & Sign In", e -> {
            mfaError.setVisible(false);
            String code = otpField.getValue() != null ? otpField.getValue().trim() : "";
            try {
                sessionHelper.authenticateAndRedirectToDashboard(email, rawPassword, code);
                mfaDialog.close();
            } catch (Exception ex) {
                mfaError.setText(ex.getMessage() != null ? ex.getMessage() : "Invalid authenticator code.");
                mfaError.setVisible(true);
            }
        });
        verifyBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        otpField.addKeyPressListener(Key.ENTER, e -> verifyBtn.click());

        VerticalLayout body = new VerticalLayout(desc, otpField, mfaError);
        body.setPadding(false);
        mfaDialog.add(body);
        mfaDialog.getFooter().add(new Button("Cancel", e -> mfaDialog.close()), verifyBtn);
        mfaDialog.open();
    }

    private void loadBrowserSavedAccounts() {
        UI.getCurrent().getPage()
                .executeJs("return localStorage.getItem($0) || '[]';", VaadinAuthSessionHelper.SAVED_ACCOUNTS_KEY)
                .then(String.class, this::openAccountChooserDialog);
    }

    private void openAccountChooserDialog(String json) {
        List<SavedAccount> accounts = parseSavedAccounts(json);

        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Choose an account");
        dialog.setWidth("420px");

        if (accounts.isEmpty()) {
            Paragraph emptyMsg = new Paragraph(
                    "No emails saved on this browser yet. Sign in once or register a new account, "
                            + "and your saved emails on this device will sign in directly on click.");
            emptyMsg.getStyle().set("color", "var(--lumo-secondary-text-color)");
            dialog.add(emptyMsg);

            Button useEmailBtn = new Button("Enter Email Manually", e -> {
                dialog.close();
                emailField.focus();
            });
            useEmailBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
            dialog.getFooter().add(new Button("Close", e -> dialog.close()), useEmailBtn);
            dialog.open();
            return;
        }

        boolean directAllowed = sessionHelper.isDirectEmailLoginAllowed();
        Paragraph hint = new Paragraph(directAllowed
                ? "Click an email below to sign in directly:"
                : "Click an email below to pre-fill the sign-in form:");
        hint.getStyle().set("margin", "0 0 0.5rem 0")
                .set("font-size", "0.85rem")
                .set("color", "var(--lumo-secondary-text-color)");

        VerticalLayout list = new VerticalLayout(hint);
        list.setPadding(false);
        list.setSpacing(true);

        for (SavedAccount acct : accounts) {
            Div info = new Div();
            info.getStyle().set("flex", "1").set("cursor", "pointer");

            Span name = new Span(acct.fullName() != null && !acct.fullName().isBlank() ? acct.fullName() : acct.email());
            name.getStyle().set("font-weight", "600").set("display", "block");
            Span email = new Span(acct.email());
            email.getStyle().set("font-size", "0.85rem").set("color", "var(--lumo-primary-text-color)")
                    .set("display", "block");
            String metaText = (acct.organizationName() != null && !acct.organizationName().isBlank()
                    ? acct.organizationName() + " • " : "") + (acct.primaryRole() != null ? acct.primaryRole() : "USER");
            Span meta = new Span(metaText);
            meta.getStyle().set("font-size", "0.75rem").set("color", "var(--lumo-secondary-text-color)")
                    .set("display", "block");
            info.add(name, email, meta);

            HorizontalLayout row = new HorizontalLayout();
            row.setWidthFull();
            row.setAlignItems(FlexComponent.Alignment.CENTER);
            row.getStyle()
                    .set("padding", "0.65rem 0.85rem")
                    .set("border", "1px solid var(--lumo-contrast-15pct)")
                    .set("border-radius", "8px")
                    .set("cursor", "pointer")
                    .set("box-sizing", "border-box");

            info.addClickListener(ev -> {
                if (directAllowed) {
                    directSignInSavedAccount(acct.email(), dialog);
                } else {
                    dialog.close();
                    emailField.setValue(acct.email());
                    passwordField.clear();
                    passwordField.focus();
                }
            });

            Button forgetBtn = new Button(VaadinIcon.CLOSE_SMALL.create(), ev -> {
                UI.getCurrent().getPage().executeJs("""
                        try {
                          const key = $1;
                          const arr = JSON.parse(localStorage.getItem(key) || '[]').filter(a => a && a.email !== $0);
                          localStorage.setItem(key, JSON.stringify(arr));
                        } catch (e) {}
                        """, acct.email(), VaadinAuthSessionHelper.SAVED_ACCOUNTS_KEY);
                list.remove(row);
            });
            forgetBtn.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
            forgetBtn.getElement().setAttribute("title", "Remove from this browser");

            row.add(info, forgetBtn);
            row.expand(info);
            list.add(row);
        }

        dialog.add(list);
        Button anotherBtn = new Button("Use another email", e -> {
            dialog.close();
            emailField.clear();
            passwordField.clear();
            emailField.focus();
        });
        dialog.getFooter().add(anotherBtn, new Button("Cancel", e -> dialog.close()));
        dialog.open();
    }

    private void directSignInSavedAccount(String email, Dialog dialog) {
        errorBanner.setVisible(false);
        dialog.close();
        try {
            sessionHelper.authenticateDirectByEmail(email);
        } catch (Exception ex) {
            errorBanner.setText("Unable to sign in directly for " + email + ": " + ex.getMessage());
            errorBanner.setVisible(true);
            Notification.show("Direct sign-in failed for " + email)
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    private List<SavedAccount> parseSavedAccounts(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            SavedAccount[] parsed = objectMapper.readValue(json, SavedAccount[].class);
            return parsed != null
                    ? Arrays.stream(parsed).filter(a -> a != null && a.email() != null && !a.email().isBlank()).toList()
                    : List.of();
        } catch (Exception ex) {
            return List.of();
        }
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        if (authenticationContext.isAuthenticated()) {
            event.forwardTo("");
            return;
        }
        if (event.getLocation().getQueryParameters().getParameters().containsKey("error")) {
            errorBanner.setText("Invalid email or password.");
            errorBanner.setVisible(true);
        }
    }

    public record SavedAccount(String email, String fullName, String organizationName, String primaryRole) {
    }
}
