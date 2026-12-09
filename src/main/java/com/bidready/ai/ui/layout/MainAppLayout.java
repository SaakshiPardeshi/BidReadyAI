package com.bidready.ai.ui.layout;

import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import com.bidready.ai.ui.views.AuditTrailView;
import com.bidready.ai.ui.views.BidderManagementView;
import com.bidready.ai.ui.views.BidderProfileView;
import com.bidready.ai.ui.views.DashboardView;
import com.bidready.ai.ui.views.DocumentVaultView;
import com.bidready.ai.ui.views.IntegrationsView;
import com.bidready.ai.ui.views.ReportsView;
import com.bidready.ai.ui.views.SettingsView;
import com.bidready.ai.ui.views.TenderManagementView;
import com.bidready.ai.ui.views.UserManagementView;
import com.bidready.ai.ui.views.VerificationCasesView;
import com.vaadin.flow.component.applayout.AppLayout;
import com.vaadin.flow.component.applayout.DrawerToggle;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.sidenav.SideNav;
import com.vaadin.flow.component.sidenav.SideNavItem;
import com.vaadin.flow.spring.security.AuthenticationContext;
import jakarta.annotation.security.PermitAll;

import java.util.stream.Collectors;

/**
 * Shared enterprise navigation shell with role-filtered SideNav and session logout.
 */
@PermitAll
public class MainAppLayout extends AppLayout {

    private final transient AuthenticationContext authenticationContext;

    public MainAppLayout(AuthenticationContext authenticationContext) {
        this.authenticationContext = authenticationContext;
        createHeader();
        createDrawer();
    }

    private void createHeader() {
        H1 logo = new H1("BidReady AI");
        logo.getStyle().set("font-size", "1.125rem").set("margin", "0");

        Span userBadge = new Span();
        authenticationContext.getAuthenticatedUser(BidReadyUserPrincipal.class).ifPresent(user -> {
            String roles = user.getRoleNames().stream().map(Enum::name).collect(Collectors.joining(", "));
            userBadge.setText(user.getFullName() + " (" + roles + ")");
        });
        userBadge.getStyle().set("font-size", "0.875rem").set("color", "var(--lumo-secondary-text-color)");

        Button logoutBtn = new Button("Sign Out", VaadinIcon.SIGN_OUT.create(), e -> authenticationContext.logout());
        logoutBtn.addThemeVariants(ButtonVariant.LUMO_TERTIARY);

        HorizontalLayout right = new HorizontalLayout(userBadge, logoutBtn);
        right.setDefaultVerticalComponentAlignment(FlexComponent.Alignment.CENTER);

        HorizontalLayout header = new HorizontalLayout(new DrawerToggle(), logo, right);
        header.setDefaultVerticalComponentAlignment(FlexComponent.Alignment.CENTER);
        header.expand(logo);
        header.setWidthFull();
        header.addClassNames("px-m", "py-xs");
        addToNavbar(header);
    }

    private void createDrawer() {
        SideNav nav = new SideNav();
        nav.addItem(new SideNavItem("Dashboard", DashboardView.class, VaadinIcon.DASHBOARD.create()));
        nav.addItem(new SideNavItem("Tenders", TenderManagementView.class, VaadinIcon.FILE_TEXT_O.create()));
        nav.addItem(new SideNavItem("Document Vault", DocumentVaultView.class, VaadinIcon.FOLDER_OPEN.create()));
        nav.addItem(new SideNavItem("Verification Cases", VerificationCasesView.class, VaadinIcon.CHECK_SQUARE_O.create()));
        nav.addItem(new SideNavItem("PDF Reports", ReportsView.class, VaadinIcon.PRINT.create()));

        authenticationContext.getAuthenticatedUser(BidReadyUserPrincipal.class).ifPresent(user -> {
            if (user.hasRole(RoleName.BIDDER)) {
                nav.addItem(new SideNavItem("My Digital Twin", BidderProfileView.class, VaadinIcon.BUILDING.create()));
            }
            if (user.hasRole(RoleName.SYSTEM_ADMIN)
                    || user.hasRole(RoleName.PROCUREMENT_OFFICER)
                    || user.hasRole(RoleName.VERIFICATION_ANALYST)
                    || user.hasRole(RoleName.AUDITOR)) {
                nav.addItem(new SideNavItem("Bidders", BidderManagementView.class, VaadinIcon.BRIEFCASE.create()));
                nav.addItem(new SideNavItem("Audit Trail", AuditTrailView.class, VaadinIcon.SHIELD.create()));
                nav.addItem(new SideNavItem("Integrations", IntegrationsView.class, VaadinIcon.PLUG.create()));
            }
            if (user.hasRole(RoleName.SYSTEM_ADMIN)) {
                nav.addItem(new SideNavItem("User Management", UserManagementView.class, VaadinIcon.USERS.create()));
            }
            if (user.hasRole(RoleName.SYSTEM_ADMIN) || user.hasRole(RoleName.PROCUREMENT_OFFICER) || user.hasRole(RoleName.AUDITOR)) {
                nav.addItem(new SideNavItem("Settings", SettingsView.class, VaadinIcon.COG.create()));
            }
        });

        VerticalLayout wrapper = new VerticalLayout(nav);
        wrapper.setPadding(true);
        wrapper.setSizeFull();
        addToDrawer(wrapper);
    }
}
