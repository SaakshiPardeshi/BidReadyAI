package com.bidready.ai.ui.views;

import com.bidready.ai.auth.security.VaadinAuthSessionHelper;
import com.bidready.ai.auth.service.PublicRegistrationService;
import com.bidready.ai.auth.service.PublicRegistrationService.PasswordStrength;
import com.bidready.ai.auth.web.AuthDtos.RegisterRequest;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.EmailField;
import com.vaadin.flow.component.textfield.PasswordField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.router.RouterLink;
import com.vaadin.flow.server.auth.AnonymousAllowed;

/**
 * Self-service registration page: creates an isolated Bidder Organization account,
 * validates password strength live below the first password field, and redirects straight to Dashboard.
 */
@Route("register")
@PageTitle("Register | BidReady AI")
@AnonymousAllowed
public class RegisterView extends VerticalLayout {

    public RegisterView(PublicRegistrationService registrationService, VaadinAuthSessionHelper sessionHelper) {
        setSizeFull();
        setAlignItems(Alignment.CENTER);
        setJustifyContentMode(JustifyContentMode.CENTER);
        getStyle().set("background", "var(--lumo-contrast-5pct)");

        H1 brand = new H1("BidReady AI");
        brand.getStyle().set("margin", "0 0 0.25rem 0").set("font-size", "2rem");
        Paragraph subtitle = new Paragraph("Create your Bidder Organization workspace");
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
                .set("max-width", "420px")
                .set("box-sizing", "border-box");

        H2 heading = new H2("Register");
        heading.getStyle().set("margin", "0 0 0.25rem 0").set("font-size", "1.35rem");

        TextField fullNameField = new TextField("Full Name");
        fullNameField.setWidthFull();
        fullNameField.setRequiredIndicatorVisible(true);

        TextField orgNameField = new TextField("Company / Organization Name");
        orgNameField.setWidthFull();
        orgNameField.setRequiredIndicatorVisible(true);

        EmailField emailField = new EmailField("Email");
        emailField.setWidthFull();
        emailField.setPlaceholder("you@company.com");
        emailField.setRequiredIndicatorVisible(true);

        PasswordField passwordField = new PasswordField("Password");
        passwordField.setWidthFull();
        passwordField.setRequiredIndicatorVisible(true);
        passwordField.setValueChangeMode(ValueChangeMode.EAGER);

        Span strengthLabel = new Span();
        strengthLabel.setVisible(false);
        strengthLabel.getStyle()
                .set("font-size", "0.78rem")
                .set("font-weight", "500")
                .set("margin-top", "-0.35rem")
                .set("display", "block");

        passwordField.addValueChangeListener(ev -> {
            PasswordStrength s = PublicRegistrationService.evaluatePasswordStrength(ev.getValue());
            if (s.message().isEmpty()) {
                strengthLabel.setVisible(false);
            } else {
                strengthLabel.setText(s.message());
                strengthLabel.getStyle().set("color", s.colorHex());
                strengthLabel.setVisible(true);
            }
        });

        PasswordField confirmPasswordField = new PasswordField("Confirm Password");
        confirmPasswordField.setWidthFull();
        confirmPasswordField.setRequiredIndicatorVisible(true);

        Button registerBtn = new Button("Register", e -> {
            if (fullNameField.isEmpty() || orgNameField.isEmpty() || emailField.isEmpty()
                    || emailField.isInvalid() || passwordField.isEmpty()) {
                Notification.show("Please fill all fields with a valid email address.")
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            PasswordStrength strength = PublicRegistrationService.evaluatePasswordStrength(passwordField.getValue());
            if (!strength.valid()) {
                strengthLabel.setText(strength.message());
                strengthLabel.getStyle().set("color", strength.colorHex());
                strengthLabel.setVisible(true);
                Notification.show(strength.message())
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            if (!passwordField.getValue().equals(confirmPasswordField.getValue())) {
                Notification.show("Passwords do not match.")
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            try {
                registrationService.registerBidderWithEmail(new RegisterRequest(
                        fullNameField.getValue(),
                        orgNameField.getValue(),
                        emailField.getValue(),
                        passwordField.getValue()
                ));
                sessionHelper.authenticateAndRedirectToDashboard(
                        emailField.getValue(), passwordField.getValue());
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        registerBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        registerBtn.setWidthFull();
        registerBtn.getStyle().set("margin-top", "0.5rem");

        HorizontalLayout backRow = new HorizontalLayout();
        backRow.setWidthFull();
        backRow.setJustifyContentMode(FlexComponent.JustifyContentMode.CENTER);
        backRow.setAlignItems(FlexComponent.Alignment.CENTER);
        backRow.setSpacing(false);
        backRow.getStyle().set("margin-top", "0.75rem").set("font-size", "0.875rem");

        Span prompt = new Span("Already registered? ");
        prompt.getStyle().set("color", "var(--lumo-secondary-text-color)").set("margin-right", "0.35rem");
        RouterLink loginLink = new RouterLink("Login", LoginView.class);
        loginLink.getStyle().set("font-weight", "600").set("color", "var(--lumo-primary-text-color)")
                .set("text-decoration", "underline");
        backRow.add(prompt, loginLink);

        VerticalLayout body = new VerticalLayout(
                heading, fullNameField, orgNameField, emailField,
                passwordField, strengthLabel, confirmPasswordField, registerBtn, backRow);
        body.setPadding(false);
        body.setSpacing(true);
        card.add(body);

        add(brand, subtitle, card);
    }
}
