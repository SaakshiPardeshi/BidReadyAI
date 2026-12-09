package com.bidready.ai.ui.views;

import com.bidready.ai.audit.service.AuditEventService;
import com.bidready.ai.audit.service.AuditEventService.AuditEventDto;
import com.bidready.ai.audit.service.AuditEventService.AuditIntegrityReport;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.data.domain.PageRequest;

/**
 * Tamper-Evident Audit Trail viewer with cryptographic SHA-256 hash-chain verifier.
 */
@Route(value = "audit", layout = MainAppLayout.class)
@PageTitle("Audit Trail | BidReady AI")
@RolesAllowed({"SYSTEM_ADMIN", "PROCUREMENT_OFFICER", "VERIFICATION_ANALYST", "AUDITOR"})
public class AuditTrailView extends VerticalLayout {

    private final AuditEventService auditEventService;
    private final Div integrityBanner = new Div();
    private final Grid<AuditEventDto> grid = new Grid<>(AuditEventDto.class, false);

    public AuditTrailView(AuditEventService auditEventService) {
        this.auditEventService = auditEventService;
        setSizeFull();
        setPadding(true);

        Button verifyBtn = new Button("Verify Cryptographic Hash Chain", e -> runVerify());
        verifyBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Button refreshBtn = new Button("Refresh Events", e -> loadEvents());

        HorizontalLayout header = new HorizontalLayout(new H2("Tamper-Evident Audit Trail"), verifyBtn, refreshBtn);
        header.setWidthFull();
        header.setDefaultVerticalComponentAlignment(Alignment.CENTER);
        header.expand(header.getComponentAt(0));

        integrityBanner.setWidthFull();
        integrityBanner.getStyle().set("padding", "0.75rem 1rem").set("border-radius", "6px").set("font-weight", "600");

        grid.addColumn(AuditEventDto::sequenceNum).setHeader("Seq #").setAutoWidth(true);
        grid.addColumn(AuditEventDto::eventTimestamp).setHeader("Timestamp").setAutoWidth(true);
        grid.addColumn(AuditEventDto::actorRole).setHeader("Role").setAutoWidth(true);
        grid.addColumn(AuditEventDto::actionType).setHeader("Action").setAutoWidth(true);
        grid.addColumn(AuditEventDto::entityType).setHeader("Entity").setAutoWidth(true);
        grid.addColumn(AuditEventDto::reason).setHeader("Reason").setFlexGrow(1);
        grid.addColumn(e -> e.prevHash().substring(0, 12) + "...").setHeader("Prev Hash").setAutoWidth(true);
        grid.addColumn(e -> e.eventHash().substring(0, 12) + "...").setHeader("Event Hash").setAutoWidth(true);
        grid.setSizeFull();

        add(header, integrityBanner, grid);
        loadEvents();
        runVerify();
    }

    private void loadEvents() {
        grid.setItems(auditEventService.listAll(PageRequest.of(0, 100)).getContent());
    }

    private void runVerify() {
        AuditIntegrityReport rep = auditEventService.verifyChainIntegrity();
        integrityBanner.setText((rep.valid() ? "HASH CHAIN INTACT: " : "TAMPER ALERT: ") + rep.message());
        if (rep.valid()) {
            integrityBanner.getStyle().set("background", "#ecfdf5").set("border", "1px solid #10b981").set("color", "#065f46");
        } else {
            integrityBanner.getStyle().set("background", "#fef2f2").set("border", "1px solid #ef4444").set("color", "#991b1b");
        }
    }
}
