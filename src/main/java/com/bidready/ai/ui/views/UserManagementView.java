package com.bidready.ai.ui.views;

import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.service.UserAdminService;
import com.bidready.ai.auth.web.AuthDtos.CreateUserRequest;
import com.bidready.ai.auth.web.AuthDtos.OrganizationDto;
import com.bidready.ai.auth.web.AuthDtos.UserSummaryDto;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.combobox.MultiSelectComboBox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.EmailField;
import com.vaadin.flow.component.textfield.PasswordField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.util.stream.Collectors;

/**
 * SYSTEM_ADMIN view for managing users, roles, and account activation status.
 */
@Route(value = "admin/users", layout = MainAppLayout.class)
@PageTitle("User Management | BidReady AI")
@RolesAllowed("SYSTEM_ADMIN")
public class UserManagementView extends VerticalLayout {

    private final UserAdminService userAdminService;
    private final Grid<UserSummaryDto> grid = new Grid<>(UserSummaryDto.class, false);
    private final TextField searchField = new TextField();

    public UserManagementView(UserAdminService userAdminService) {
        this.userAdminService = userAdminService;
        setSizeFull();
        setPadding(true);

        searchField.setPlaceholder("Search by name or email...");
        searchField.setClearButtonVisible(true);
        Button searchBtn = new Button("Search", e -> refreshGrid());
        Button createBtn = new Button("Create User", e -> openCreateUserDialog());
        createBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        HorizontalLayout toolbar = new HorizontalLayout(searchField, searchBtn, createBtn);
        toolbar.setWidthFull();
        toolbar.expand(searchField);

        configureGrid();
        add(new H2("User & Role Management"), toolbar, grid);
        refreshGrid();
    }

    private void configureGrid() {
        grid.addColumn(UserSummaryDto::fullName).setHeader("Full Name").setAutoWidth(true);
        grid.addColumn(UserSummaryDto::email).setHeader("Email").setAutoWidth(true);
        grid.addColumn(UserSummaryDto::organizationName).setHeader("Organization").setAutoWidth(true);
        grid.addColumn(u -> u.roles().stream().map(Enum::name).collect(Collectors.joining(", ")))
                .setHeader("Roles").setAutoWidth(true);
        grid.addColumn(u -> u.active() ? "ACTIVE" : "DISABLED").setHeader("Status").setAutoWidth(true);
        grid.addComponentColumn(user -> {
            Button toggle = new Button(user.active() ? "Disable" : "Enable", e -> {
                userAdminService.setUserActiveStatus(user.id(), !user.active());
                refreshGrid();
                Notification.show("Updated user status for " + user.email())
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            });
            toggle.addThemeVariants(ButtonVariant.LUMO_SMALL);
            return toggle;
        }).setHeader("Actions");
        grid.setSizeFull();
    }

    private void refreshGrid() {
        var page = userAdminService.searchUsers(
                searchField.getValue(),
                PageRequest.of(0, 50, Sort.by("email").ascending()));
        grid.setItems(page.getContent());
    }

    private void openCreateUserDialog() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Create Platform User");

        ComboBox<OrganizationDto> orgCombo = new ComboBox<>("Organization");
        orgCombo.setItems(userAdminService.listOrganizations());
        orgCombo.setItemLabelGenerator(OrganizationDto::name);
        orgCombo.setWidthFull();

        TextField fullName = new TextField("Full Name");
        fullName.setWidthFull();
        EmailField email = new EmailField("Email");
        email.setWidthFull();
        PasswordField password = new PasswordField("Temporary Password (min 8 chars)");
        password.setWidthFull();

        MultiSelectComboBox<RoleName> roles = new MultiSelectComboBox<>("Roles");
        roles.setItems(RoleName.values());
        roles.setWidthFull();

        VerticalLayout form = new VerticalLayout(orgCombo, fullName, email, password, roles);
        form.setPadding(false);

        Button save = new Button("Save", e -> {
            if (orgCombo.getValue() == null || email.isEmpty() || fullName.isEmpty()
                    || password.getValue().length() < 8 || roles.getSelectedItems().isEmpty()) {
                Notification.show("Please fill all fields and select at least one role (password >= 8 chars).")
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            try {
                userAdminService.createUser(new CreateUserRequest(
                        orgCombo.getValue().id(),
                        email.getValue(),
                        fullName.getValue(),
                        password.getValue(),
                        roles.getSelectedItems()));
                dialog.close();
                refreshGrid();
                Notification.show("User created successfully")
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Button cancel = new Button("Cancel", e -> dialog.close());

        dialog.add(form);
        dialog.getFooter().add(cancel, save);
        dialog.open();
    }
}
