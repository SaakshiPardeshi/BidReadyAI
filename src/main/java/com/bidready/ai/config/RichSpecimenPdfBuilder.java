package com.bidready.ai.config;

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

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

/**
 * Generates executive A4 OpenPDF procurement NITs and statutory/corporate specimen documents
 * with structured banners, bordered metadata tables, clause schedules, and signatory blocks.
 */
public final class RichSpecimenPdfBuilder {

    private static final Color NAVY = new Color(23, 49, 107);
    private static final Color SLATE_HEAD = new Color(226, 232, 240);
    private static final Color ZEBRA = new Color(248, 250, 252);
    private static final Color BORDER = new Color(203, 213, 225);

    private static final Font BANNER_TITLE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14, Color.WHITE);
    private static final Font BANNER_SUB = FontFactory.getFont(FontFactory.HELVETICA, 9, new Color(219, 234, 254));
    private static final Font SECTION_HEAD = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, NAVY);
    private static final Font TH_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.BLACK);
    private static final Font TD_FONT = FontFactory.getFont(FontFactory.HELVETICA, 9, Color.DARK_GRAY);
    private static final Font TD_BOLD = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.BLACK);
    private static final Font FOOT_FONT = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 8, Color.GRAY);

    private RichSpecimenPdfBuilder() {
    }

    public record PageSection(
            String bannerTitle,
            String bannerSubtitle,
            Map<String, String> metadataRows,
            String bodyHeading,
            List<String> narrativeLines,
            List<String> tableHeaders,
            List<List<String>> tableRows,
            String signatoryBlock
    ) {
    }

    public static byte[] buildPdf(List<PageSection> pages) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 34, 34, 34, 34);
            PdfWriter.getInstance(doc, baos);
            doc.open();

            for (int p = 0; p < pages.size(); p++) {
                if (p > 0) {
                    doc.newPage();
                }
                renderSection(doc, pages.get(p), p + 1, pages.size());
            }

            doc.close();
            return baos.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to build styled specimen PDF", ex);
        }
    }

    private static void renderSection(Document doc, PageSection s, int pageNum, int totalPages) throws DocumentException {
        PdfPTable banner = new PdfPTable(1);
        banner.setWidthPercentage(100);
        PdfPCell cell = new PdfPCell();
        cell.setBackgroundColor(NAVY);
        cell.setPadding(12);
        cell.setBorderWidth(0);
        Paragraph pTitle = new Paragraph(s.bannerTitle(), BANNER_TITLE);
        Paragraph pSub = new Paragraph(s.bannerSubtitle(), BANNER_SUB);
        pSub.setSpacingBefore(3);
        cell.addElement(pTitle);
        cell.addElement(pSub);
        banner.addCell(cell);
        banner.setSpacingAfter(10);
        doc.add(banner);

        if (s.metadataRows() != null && !s.metadataRows().isEmpty()) {
            PdfPTable meta = new PdfPTable(new float[]{2.0f, 4.0f});
            meta.setWidthPercentage(100);
            meta.setSpacingAfter(10);
            int idx = 0;
            for (var entry : s.metadataRows().entrySet()) {
                Color bg = (idx++ % 2 == 0) ? Color.WHITE : ZEBRA;
                PdfPCell k = styledCell(entry.getKey(), TD_BOLD, bg);
                PdfPCell v = styledCell(entry.getValue(), TD_FONT, bg);
                meta.addCell(k);
                meta.addCell(v);
            }
            doc.add(meta);
        }

        if (s.bodyHeading() != null && !s.bodyHeading().isBlank()) {
            Paragraph h = new Paragraph(s.bodyHeading(), SECTION_HEAD);
            h.setSpacingBefore(4);
            h.setSpacingAfter(6);
            doc.add(h);
        }

        if (s.narrativeLines() != null) {
            for (String line : s.narrativeLines()) {
                Paragraph p = new Paragraph(line, TD_FONT);
                p.setSpacingAfter(4);
                p.setLeading(13);
                doc.add(p);
            }
        }

        if (s.tableHeaders() != null && !s.tableHeaders().isEmpty() && s.tableRows() != null) {
            PdfPTable table = new PdfPTable(s.tableHeaders().size());
            table.setWidthPercentage(100);
            table.setSpacingBefore(6);
            table.setSpacingAfter(10);
            for (String col : s.tableHeaders()) {
                PdfPCell hc = styledCell(col, TH_FONT, SLATE_HEAD);
                hc.setPadding(6);
                table.addCell(hc);
            }
            int rIdx = 0;
            for (List<String> row : s.tableRows()) {
                Color bg = (rIdx++ % 2 == 0) ? Color.WHITE : ZEBRA;
                for (String val : row) {
                    table.addCell(styledCell(val != null ? val : "-", TD_FONT, bg));
                }
            }
            doc.add(table);
        }

        if (s.signatoryBlock() != null && !s.signatoryBlock().isBlank()) {
            PdfPTable sig = new PdfPTable(1);
            sig.setWidthPercentage(100);
            sig.setSpacingBefore(12);
            PdfPCell sc = styledCell(s.signatoryBlock(), TD_FONT, ZEBRA);
            sc.setPadding(8);
            sig.addCell(sc);
            doc.add(sig);
        }

        Paragraph footer = new Paragraph(
                "Document Page " + pageNum + " of " + totalPages + " | Generated for BidReady AI Procurement Compliance Workspace",
                FOOT_FONT);
        footer.setAlignment(Element.ALIGN_RIGHT);
        footer.setSpacingBefore(12);
        doc.add(footer);
    }

    private static PdfPCell styledCell(String text, Font font, Color bg) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setBackgroundColor(bg);
        c.setBorderColor(BORDER);
        c.setPadding(5);
        return c;
    }
}
