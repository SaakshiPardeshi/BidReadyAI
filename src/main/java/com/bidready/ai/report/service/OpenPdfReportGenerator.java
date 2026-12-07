package com.bidready.ai.report.service;

import com.bidready.ai.report.domain.ReportType;
import com.bidready.ai.verification.web.WorkspaceDtos.WorkspaceSnapshotDto;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Generates professional, cleanly styled PDF reports using OpenPDF 2.0.3
 * strictly from grounded database records (no fabricated claims).
 */
@Service
public class OpenPdfReportGenerator {

    private static final Color HEADER_BG = new Color(30, 58, 138);
    private static final Color TABLE_HEAD_BG = new Color(226, 232, 240);
    private static final Color ALT_ROW_BG = new Color(248, 250, 252);
    private static final Font TITLE_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, Color.WHITE);
    private static final Font SECTION_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11, HEADER_BG);
    private static final Font BODY_FONT = FontFactory.getFont(FontFactory.HELVETICA, 9, Color.DARK_GRAY);
    private static final Font BOLD_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.BLACK);
    private static final Font SMALL_FONT = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 8, Color.GRAY);

    public byte[] generatePdf(
            ReportType reportType,
            WorkspaceSnapshotDto ws,
            Map<UUID, String> versionShaHashes,
            List<String> auditLogSummaries) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 32, 32, 32, 32);
            PdfWriter.getInstance(doc, out);
            doc.open();

            addBanner(doc, reportTitle(reportType), ws);
            addCaseSummaryTable(doc, ws);

            switch (reportType) {
                case BIDDER_COMPLIANCE -> renderBidderCompliance(doc, ws);
                case PROCUREMENT_OFFICER -> renderProcurementOfficer(doc, ws);
                case AUDIT_REPORT -> renderAuditReport(doc, ws, versionShaHashes, auditLogSummaries);
                case GAP_CLOSURE -> renderGapClosure(doc, ws);
                default -> throw new IllegalArgumentException("Unsupported PDF report type: " + reportType);
            }

            addFooter(doc, reportType);
            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate OpenPDF report for " + reportType, ex);
        }
    }

    private void addBanner(Document doc, String title, WorkspaceSnapshotDto ws) throws DocumentException {
        PdfPTable banner = new PdfPTable(1);
        banner.setWidthPercentage(100);
        PdfPCell cell = new PdfPCell(new Phrase("BidReady AI — " + title, TITLE_FONT));
        cell.setBackgroundColor(HEADER_BG);
        cell.setPadding(10);
        cell.setBorderWidth(0);
        banner.addCell(cell);
        doc.add(banner);

        Paragraph sub = new Paragraph("Case: " + ws.caseSummary().caseCode()
                + " | Tender: " + ws.caseSummary().tenderReferenceNo()
                + " (v" + ws.caseSummary().tenderVersionNumber() + ")"
                + " | Bidder: " + ws.caseSummary().bidderLegalName()
                + " | Generated: " + Instant.now(), SMALL_FONT);
        sub.setSpacingAfter(8);
        doc.add(sub);
    }

    private void addCaseSummaryTable(Document doc, WorkspaceSnapshotDto ws) throws DocumentException {
        var s = ws.caseSummary();
        PdfPTable tbl = new PdfPTable(new float[]{1.5f, 2f, 1.5f, 2f});
        tbl.setWidthPercentage(100);
        tbl.setSpacingAfter(10);
        addKV(tbl, "Case Mode", String.valueOf(s.caseMode()));
        addKV(tbl, "Case Status", String.valueOf(s.status()));
        addKV(tbl, "Weighted Score", s.overallScore() != null ? s.overallScore() + "%" : "Not Evaluated");
        addKV(tbl, "Critical Blocker", s.hasCriticalBlocker() ? "YES — ELIGIBILITY BLOCKED" : "NONE");
        addKV(tbl, "Preliminary Risk", String.valueOf(s.overallRiskLevel()));
        addKV(tbl, "Linked Docs", String.valueOf(ws.linkedDocuments().size()));
        doc.add(tbl);
    }

    private void renderBidderCompliance(Document doc, WorkspaceSnapshotDto ws) throws DocumentException {
        addSection(doc, "1. Requirement Evaluation Summary");
        PdfPTable reqTbl = table(new float[]{1.2f, 2.2f, 1.4f, 1.6f, 2.6f},
                "Code", "Requirement", "Criticality", "Status", "Explanation");
        for (var r : ws.requirements()) {
            addRow(reqTbl, r.requirementCode(), r.title(), String.valueOf(r.criticality()),
                    String.valueOf(r.status()), truncate(r.explanation(), 180));
        }
        doc.add(reqTbl);

        addSection(doc, "2. Cross-Document Consistency Findings");
        PdfPTable crossTbl = table(new float[]{1.5f, 1.5f, 2.0f, 3.0f},
                "Check", "Status", "Values", "Finding");
        if (ws.crossChecks().isEmpty()) {
            addRow(crossTbl, "-", "NONE", "-", "No cross-document checks recorded.");
        } else {
            for (var c : ws.crossChecks()) {
                addRow(crossTbl, c.checkCode(), String.valueOf(c.matchStatus()),
                        safe(c.leftValue()) + " vs " + safe(c.rightValue()), truncate(c.explanation(), 140));
            }
        }
        doc.add(crossTbl);

        addSection(doc, "3. Key Recommendations & Human Review Status");
        PdfPTable recTbl = table(new float[]{1.2f, 1.2f, 3.6f, 1.5f},
                "Req", "Priority", "Action Recommended", "Status");
        if (ws.recommendations().isEmpty()) {
            addRow(recTbl, "-", "-", "No remediation recommendations required.", "CLOSED");
        } else {
            for (var rec : ws.recommendations()) {
                addRow(recTbl, safe(rec.requirementCode()), String.valueOf(rec.priority()),
                        truncate(rec.actionText(), 160), String.valueOf(rec.progressStatus()));
            }
        }
        doc.add(recTbl);
    }

    private void renderProcurementOfficer(Document doc, WorkspaceSnapshotDto ws) throws DocumentException {
        addSection(doc, "1. Mandatory, Eligibility, Financial & Technical Rule Checks");
        PdfPTable tbl = table(new float[]{1.1f, 1.4f, 1.3f, 1.5f, 1.2f, 2.5f},
                "Code", "Category", "Criticality", "Status", "Label", "Rule & Reasoning");
        for (var r : ws.requirements()) {
            addRow(tbl, r.requirementCode(), String.valueOf(r.category()), String.valueOf(r.criticality()),
                    String.valueOf(r.status()), String.valueOf(r.verificationLabel()),
                    "[" + safe(r.ruleCode()) + " v" + safe(r.ruleVersion()) + "] " + truncate(r.explanation(), 140));
        }
        doc.add(tbl);

        addSection(doc, "2. Risk Findings & Officer Comments");
        PdfPTable riskTbl = table(new float[]{1.4f, 1.1f, 1.2f, 3.3f},
                "Category", "Severity", "Requirement", "Reason & Impact");
        if (ws.risks().isEmpty()) {
            addRow(riskTbl, "-", "LOW", "-", "No risks flagged.");
        } else {
            for (var rk : ws.risks()) {
                addRow(riskTbl, String.valueOf(rk.riskCategory()), String.valueOf(rk.severity()),
                        safe(rk.requirementCode()), truncate(rk.reason(), 160));
            }
        }
        doc.add(riskTbl);

        addSection(doc, "3. Officer Comments & Human Decision History");
        PdfPTable decTbl = table(new float[]{1.4f, 1.4f, 1.6f, 2.6f},
                "Actor / Scope", "From -> To", "Timestamp", "Justification / Comment");
        for (var d : ws.humanDecisions()) {
            addRow(decTbl, d.decidedByName() + " (" + d.decisionScope() + ")",
                    safe(d.previousStatus()) + " -> " + d.newStatus(),
                    String.valueOf(d.decidedAt()), d.reason());
        }
        for (var c : ws.comments()) {
            addRow(decTbl, c.authorName() + " (COMMENT)", safe(c.requirementCode()),
                    String.valueOf(c.createdAt()), c.commentText());
        }
        if (ws.humanDecisions().isEmpty() && ws.comments().isEmpty()) {
            addRow(decTbl, "-", "-", "-", "No manual officer comments or decisions recorded yet.");
        }
        doc.add(decTbl);
    }

    private void renderAuditReport(
            Document doc,
            WorkspaceSnapshotDto ws,
            Map<UUID, String> versionShaHashes,
            List<String> auditLogSummaries) throws DocumentException {
        addSection(doc, "1. Linked Document Vault Evidence & SHA-256 Hashes");
        PdfPTable docTbl = table(new float[]{1.4f, 2.2f, 0.8f, 1.4f, 2.6f},
                "Type", "Title", "Ver", "Reuse Check", "SHA-256");
        for (var d : ws.linkedDocuments()) {
            addRow(docTbl, d.documentType(), d.title(), "v" + d.versionNumber(),
                    String.valueOf(d.reuseCheckStatus()),
                    versionShaHashes.getOrDefault(d.documentVersionId(), "N/A"));
        }
        doc.add(docTbl);

        addSection(doc, "2. Extracted Evidence Fields & Rule Versions");
        PdfPTable fldTbl = table(new float[]{1.4f, 1.4f, 2.0f, 1.0f, 1.2f},
                "Doc Type", "Field Key", "Value / Normalized", "Page", "Confidence");
        for (var f : ws.extractedFields()) {
            addRow(fldTbl, f.documentType(), f.fieldKey(),
                    truncate(safe(f.fieldValue()) + " [" + safe(f.normalizedValue()) + "]", 90),
                    f.pageNumber() != null ? "p." + f.pageNumber() : "-",
                    f.confidence() != null ? String.valueOf(f.confidence()) : "-");
        }
        doc.add(fldTbl);

        addSection(doc, "3. Overrides, Clarifications & Audit Trail Events");
        PdfPTable audTbl = table(new float[]{1.5f, 1.5f, 4.0f}, "Event / Scope", "Actor", "Detail");
        for (var d : ws.humanDecisions()) {
            addRow(audTbl, String.valueOf(d.decisionScope()), d.decidedByName(),
                    safe(d.previousStatus()) + " -> " + d.newStatus() + " | " + d.reason());
        }
        for (var cr : ws.clarifications()) {
            addRow(audTbl, "CLARIFICATION (" + cr.status() + ")", cr.requestedByName(),
                    cr.subject() + " — " + cr.message()
                            + (cr.bidderResponse() != null ? " | Response: " + cr.bidderResponse() : ""));
        }
        for (String ev : auditLogSummaries) {
            addRow(audTbl, "AUDIT_CHAIN", "SYSTEM", ev);
        }
        if (ws.humanDecisions().isEmpty() && ws.clarifications().isEmpty() && auditLogSummaries.isEmpty()) {
            addRow(audTbl, "-", "-", "No overrides or external audit log records yet.");
        }
        doc.add(audTbl);
    }

    private void renderGapClosure(Document doc, WorkspaceSnapshotDto ws) throws DocumentException {
        addSection(doc, "1. Compliance Gap Closure & Remediation Plan");
        PdfPTable tbl = table(new float[]{1.0f, 1.4f, 1.8f, 2.2f, 2.0f, 1.2f},
                "Priority", "Requirement", "Missing / Weak Item", "Action Required", "Where to Obtain", "Progress");
        if (ws.gapClosureItems().isEmpty()) {
            addRow(tbl, "LOW", "-", "None", "No open compliance gaps detected.", "-", "CLOSED");
        } else {
            for (var g : ws.gapClosureItems()) {
                addRow(tbl, String.valueOf(g.priority()), safe(g.requirementCode()),
                        g.missingOrWeakItem(), truncate(g.actionRequired(), 140),
                        safe(g.whereToObtain()), String.valueOf(g.progressStatus()));
            }
        }
        doc.add(tbl);
    }

    private void addFooter(Document doc, ReportType type) throws DocumentException {
        Paragraph footer = new Paragraph(
                "\nDisclaimer: Generated by BidReady AI (" + type + "). AI-assisted extraction requires verification "
                        + "and final procurement eligibility decisions remain strictly with authorized human officers. "
                        + "External registry checks labeled DEMO_SIMULATED are sandbox demonstrations unless LIVE_VERIFIED.",
                SMALL_FONT);
        footer.setSpacingBefore(12);
        doc.add(footer);
    }

    private void addSection(Document doc, String text) throws DocumentException {
        Paragraph p = new Paragraph(text, SECTION_FONT);
        p.setSpacingBefore(8);
        p.setSpacingAfter(4);
        doc.add(p);
    }

    private PdfPTable table(float[] widths, String... headers) {
        PdfPTable tbl = new PdfPTable(widths);
        tbl.setWidthPercentage(100);
        tbl.setSpacingAfter(8);
        for (String h : headers) {
            PdfPCell c = new PdfPCell(new Phrase(h, BOLD_FONT));
            c.setBackgroundColor(TABLE_HEAD_BG);
            c.setPadding(5);
            tbl.addCell(c);
        }
        return tbl;
    }

    private void addRow(PdfPTable tbl, String... values) {
        boolean alt = (tbl.size() % 2) == 0;
        for (String v : values) {
            PdfPCell c = new PdfPCell(new Phrase(safe(v), BODY_FONT));
            if (alt) {
                c.setBackgroundColor(ALT_ROW_BG);
            }
            c.setPadding(4);
            tbl.addCell(c);
        }
    }

    private void addKV(PdfPTable tbl, String k, String v) {
        PdfPCell kc = new PdfPCell(new Phrase(k, BOLD_FONT));
        kc.setBackgroundColor(TABLE_HEAD_BG);
        kc.setPadding(4);
        PdfPCell vc = new PdfPCell(new Phrase(safe(v), BODY_FONT));
        vc.setPadding(4);
        vc.setHorizontalAlignment(Element.ALIGN_LEFT);
        tbl.addCell(kc);
        tbl.addCell(vc);
    }

    private String reportTitle(ReportType type) {
        return switch (type) {
            case BIDDER_COMPLIANCE -> "Bidder Compliance Readiness Report";
            case PROCUREMENT_OFFICER -> "Procurement Officer Evaluation Report";
            case AUDIT_REPORT -> "Verification & Evidence Audit Report";
            case GAP_CLOSURE -> "Compliance Gap Closure Action Plan";
            default -> type.name();
        };
    }

    private String safe(String s) {
        return s != null ? s : "-";
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return "-";
        }
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }
}
