package com.bidready.ai.ui.components;

import com.bidready.ai.audit.service.EvidenceLineageService.EvidenceLineageDto;
import com.vaadin.flow.component.Html;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reusable offline-safe SVG chart and traceability-graph builder for Vaadin Flow views.
 * Produces single-root escaped HTML fragments with zero external CDN dependencies.
 */
public final class SvgChartBuilder {

    private static final List<String> PALETTE = List.of(
            "#2563eb", "#16a34a", "#dc2626", "#d97706", "#7c3aed", "#0891b2", "#475569"
    );

    private SvgChartBuilder() {
    }

    public static Html donutChart(
            String title,
            Map<String, Long> data,
            Map<String, String> colorOverrides,
            String centerTop,
            String centerBottom) {
        long total = data == null ? 0 : data.values().stream().mapToLong(Long::longValue).sum();
        StringBuilder sb = new StringBuilder();
        sb.append("<div style='background:var(--lumo-base-color);border:1px solid var(--lumo-contrast-15pct);")
                .append("border-radius:10px;padding:1rem;flex:1;min-width:280px;box-sizing:border-box;'>");
        sb.append("<div style='font-weight:600;font-size:0.95rem;margin-bottom:0.75rem;color:var(--lumo-header-text-color);'>")
                .append(esc(title)).append("</div>");

        if (total <= 0) {
            sb.append("<div style='color:var(--lumo-secondary-text-color);font-size:0.85rem;padding:1.25rem 0;'>")
                    .append("No records to chart yet.</div></div>");
            return new Html(sb.toString());
        }

        double r = 46.0;
        double circumference = 2.0 * Math.PI * r;
        double offset = 0.0;

        sb.append("<div style='display:flex;align-items:center;gap:1.15rem;flex-wrap:wrap;'>");
        sb.append("<svg width='132' height='132' viewBox='0 0 132 132' style='flex-shrink:0;'>");
        sb.append("<circle cx='66' cy='66' r='46' fill='none' stroke='#e2e8f0' stroke-width='16'/>");

        int idx = 0;
        for (var entry : data.entrySet()) {
            long val = entry.getValue();
            if (val <= 0) {
                idx++;
                continue;
            }
            double dash = (val * 1.0 / total) * circumference;
            String color = resolveColor(entry.getKey(), colorOverrides, idx++);
            sb.append(String.format(Locale.ROOT,
                    "<circle cx='66' cy='66' r='46' fill='none' stroke='%s' stroke-width='16' "
                            + "stroke-dasharray='%.2f %.2f' stroke-dashoffset='%.2f' transform='rotate(-90 66 66)'/>",
                    color, dash, Math.max(0.0, circumference - dash), -offset));
            offset += dash;
        }

        sb.append("<text x='66' y='63' text-anchor='middle' font-size='15' font-weight='700' fill='#0f172a'>")
                .append(esc(centerTop)).append("</text>");
        sb.append("<text x='66' y='79' text-anchor='middle' font-size='9.5' fill='#64748b'>")
                .append(esc(centerBottom)).append("</text>");
        sb.append("</svg>");

        sb.append("<div style='display:flex;flex-direction:column;gap:0.35rem;flex:1;min-width:140px;'>");
        idx = 0;
        for (var entry : data.entrySet()) {
            String color = resolveColor(entry.getKey(), colorOverrides, idx++);
            long val = entry.getValue();
            double pct = (val * 100.0) / total;
            sb.append("<div style='display:flex;align-items:center;justify-content:space-between;font-size:0.8rem;gap:0.5rem;'>");
            sb.append("<span style='display:flex;align-items:center;gap:0.4rem;color:var(--lumo-body-text-color);'>")
                    .append("<span style='width:9px;height:9px;border-radius:2px;background:").append(color).append(";display:inline-block;'></span>")
                    .append(esc(formatLabel(entry.getKey()))).append("</span>");
            sb.append(String.format(Locale.ROOT,
                    "<span style='font-weight:600;color:#0f172a;white-space:nowrap;'>%d (%.0f%%)</span>", val, pct));
            sb.append("</div>");
        }
        sb.append("</div></div></div>");
        return new Html(sb.toString());
    }

    public static Html horizontalBarChart(
            String title,
            Map<String, Long> data,
            String defaultColor,
            Map<String, String> colorOverrides) {
        StringBuilder sb = new StringBuilder();
        sb.append("<div style='background:var(--lumo-base-color);border:1px solid var(--lumo-contrast-15pct);")
                .append("border-radius:10px;padding:1rem;flex:1;min-width:260px;box-sizing:border-box;'>");
        sb.append("<div style='font-weight:600;font-size:0.95rem;margin-bottom:0.75rem;color:var(--lumo-header-text-color);'>")
                .append(esc(title)).append("</div>");

        if (data == null || data.isEmpty() || data.values().stream().noneMatch(v -> v > 0)) {
            sb.append("<div style='color:var(--lumo-secondary-text-color);font-size:0.85rem;padding:1rem 0;'>")
                    .append("No active entries to display.</div></div>");
            return new Html(sb.toString());
        }

        long max = data.values().stream().mapToLong(Long::longValue).max().orElse(1L);
        int idx = 0;
        sb.append("<div style='display:flex;flex-direction:column;gap:0.55rem;'>");
        for (var entry : data.entrySet()) {
            long val = entry.getValue();
            double widthPct = max > 0 ? Math.max((val * 100.0) / max, val > 0 ? 5.0 : 0.0) : 0.0;
            String color = (colorOverrides != null && colorOverrides.containsKey(entry.getKey()))
                    ? colorOverrides.get(entry.getKey())
                    : (defaultColor != null ? defaultColor : PALETTE.get(idx % PALETTE.size()));
            idx++;

            sb.append("<div>");
            sb.append("<div style='display:flex;justify-content:space-between;font-size:0.8rem;margin-bottom:0.2rem;'>");
            sb.append("<span>").append(esc(formatLabel(entry.getKey()))).append("</span>");
            sb.append("<span style='font-weight:600;'>").append(val).append("</span>");
            sb.append("</div>");
            sb.append("<svg width='100%' height='10' viewBox='0 0 200 10' preserveAspectRatio='none' style='display:block;border-radius:5px;overflow:hidden;'>");
            sb.append("<rect x='0' y='0' width='200' height='10' rx='5' fill='#e2e8f0'/>");
            sb.append(String.format(Locale.ROOT,
                    "<rect x='0' y='0' width='%.2f' height='10' rx='5' fill='%s'/>",
                    (widthPct * 2.0), color));
            sb.append("</svg></div>");
        }
        sb.append("</div></div>");
        return new Html(sb.toString());
    }

    public static Html scoreGaugeRing(String title, double scorePct, boolean criticalBlocked, String subtitle) {
        double clamped = Math.max(0.0, Math.min(100.0, scorePct));
        double r = 42.0;
        double circ = 2.0 * Math.PI * r;
        double fill = (clamped / 100.0) * circ;
        String ringColor = criticalBlocked ? "#dc2626"
                : (clamped >= 80.0 ? "#16a34a" : (clamped >= 55.0 ? "#2563eb" : "#d97706"));

        StringBuilder sb = new StringBuilder();
        sb.append("<div style='background:var(--lumo-base-color);border:1px solid var(--lumo-contrast-15pct);")
                .append("border-radius:10px;padding:1rem;min-width:230px;display:flex;align-items:center;gap:1rem;box-sizing:border-box;'>");
        sb.append("<svg width='106' height='106' viewBox='0 0 106 106' style='flex-shrink:0;'>");
        sb.append("<circle cx='53' cy='53' r='42' fill='none' stroke='#e2e8f0' stroke-width='11'/>");
        sb.append(String.format(Locale.ROOT,
                "<circle cx='53' cy='53' r='42' fill='none' stroke='%s' stroke-width='11' stroke-linecap='round' "
                        + "stroke-dasharray='%.2f %.2f' transform='rotate(-90 53 53)'/>",
                ringColor, fill, Math.max(0.0, circ - fill)));
        sb.append(String.format(Locale.ROOT,
                "<text x='53' y='54' text-anchor='middle' font-size='15' font-weight='700' fill='#0f172a'>%.1f%%</text>",
                clamped));
        sb.append("<text x='53' y='69' text-anchor='middle' font-size='8.5' fill='")
                .append(criticalBlocked ? "#dc2626" : "#475569").append("'>")
                .append(criticalBlocked ? "BLOCKED" : "SCORE").append("</text>");
        sb.append("</svg>");
        sb.append("<div><div style='font-weight:600;font-size:0.95rem;'>").append(esc(title)).append("</div>");
        sb.append("<div style='font-size:0.8rem;color:var(--lumo-secondary-text-color);margin-top:0.25rem;'>")
                .append(esc(subtitle)).append("</div></div></div>");
        return new Html(sb.toString());
    }

    public static Html stackedDistributionBar(String title, Map<String, Long> segments, Map<String, String> colors) {
        long total = segments == null ? 0 : segments.values().stream().mapToLong(Long::longValue).sum();
        StringBuilder sb = new StringBuilder();
        sb.append("<div style='background:var(--lumo-base-color);border:1px solid var(--lumo-contrast-15pct);")
                .append("border-radius:10px;padding:0.85rem 1rem;width:100%;box-sizing:border-box;'>");
        sb.append("<div style='display:flex;justify-content:space-between;align-items:center;margin-bottom:0.5rem;flex-wrap:wrap;gap:0.5rem;'>");
        sb.append("<span style='font-weight:600;font-size:0.9rem;'>").append(esc(title)).append("</span>");
        sb.append("<span style='font-size:0.8rem;color:var(--lumo-secondary-text-color);'>Total: ").append(total).append("</span>");
        sb.append("</div>");

        if (total <= 0) {
            sb.append("<div style='font-size:0.82rem;color:var(--lumo-secondary-text-color);'>No checks executed yet.</div></div>");
            return new Html(sb.toString());
        }

        sb.append("<svg width='100%' height='14' viewBox='0 0 1000 14' preserveAspectRatio='none' style='display:block;border-radius:7px;overflow:hidden;'>");
        double x = 0.0;
        int idx = 0;
        for (var e : segments.entrySet()) {
            long val = e.getValue();
            if (val <= 0) {
                idx++;
                continue;
            }
            double w = (val * 1000.0) / total;
            String color = resolveColor(e.getKey(), colors, idx++);
            sb.append(String.format(Locale.ROOT,
                    "<rect x='%.2f' y='0' width='%.2f' height='14' fill='%s'/>", x, w, color));
            x += w;
        }
        sb.append("</svg>");

        sb.append("<div style='display:flex;flex-wrap:wrap;gap:0.9rem;margin-top:0.55rem;font-size:0.78rem;'>");
        idx = 0;
        for (var e : segments.entrySet()) {
            String color = resolveColor(e.getKey(), colors, idx++);
            sb.append("<span style='display:flex;align-items:center;gap:0.35rem;'>")
                    .append("<span style='width:9px;height:9px;border-radius:2px;background:").append(color).append(";display:inline-block;'></span>")
                    .append(esc(formatLabel(e.getKey()))).append(": <b>").append(e.getValue()).append("</b></span>");
        }
        sb.append("</div></div>");
        return new Html(sb.toString());
    }

    public static Html evidenceLineageGraph(List<EvidenceLineageDto> links) {
        StringBuilder sb = new StringBuilder();
        sb.append("<div style='background:var(--lumo-base-color);border:1px solid var(--lumo-contrast-15pct);")
                .append("border-radius:10px;padding:1rem;width:100%;box-sizing:border-box;overflow-x:auto;'>");
        sb.append("<div style='font-weight:600;font-size:0.95rem;margin-bottom:0.6rem;'>")
                .append("Requirement -> Rule -> Evidence Traceability Graph</div>");

        if (links == null || links.isEmpty()) {
            sb.append("<div style='font-size:0.85rem;color:var(--lumo-secondary-text-color);'>No evidence lineage links recorded yet.</div></div>");
            return new Html(sb.toString());
        }

        List<EvidenceLineageDto> rows = links.stream().limit(8).toList();
        int rowHeight = 46;
        int svgHeight = 38 + rows.size() * rowHeight;

        sb.append(String.format(Locale.ROOT,
                "<svg width='100%%' height='%d' viewBox='0 0 920 %d' style='min-width:720px;display:block;'>",
                svgHeight, svgHeight));
        sb.append("<defs><marker id='arrow' markerWidth='8' markerHeight='8' refX='6' refY='3' orient='auto'>")
                .append("<path d='M0,0 L0,6 L6,3 z' fill='#94a3b8'/></marker></defs>");

        // Column headers
        sb.append("<text x='100' y='16' text-anchor='middle' font-size='11' font-weight='700' fill='#475569'>1. Tender Clause</text>");
        sb.append("<text x='345' y='16' text-anchor='middle' font-size='11' font-weight='700' fill='#475569'>2. Compliance Rule</text>");
        sb.append("<text x='575' y='16' text-anchor='middle' font-size='11' font-weight='700' fill='#475569'>3. Verdict</text>");
        sb.append("<text x='805' y='16' text-anchor='middle' font-size='11' font-weight='700' fill='#475569'>4. Vault Evidence</text>");

        for (int i = 0; i < rows.size(); i++) {
            EvidenceLineageDto l = rows.get(i);
            int y = 30 + i * rowHeight;
            int cy = y + 16;

            String verdictColor = statusColor(l.resultStatus());
            String clauseNode = truncate(l.requirementCode() + (l.clauseReference() != null ? " (" + l.clauseReference() + ")" : ""), 24);
            String ruleNode = truncate(l.ruleCode() != null ? l.ruleCode().replace("RULE_", "") : "RULE", 24);
            String verdictNode = truncate(l.resultStatus() != null ? formatLabel(l.resultStatus()) : "-", 20);
            String evNode = l.documentType() != null
                    ? truncate(l.documentType() + (l.extractedFieldKey() != null ? ": " + l.extractedFieldKey() : ""), 26)
                    : "No Document Linked";

            // Connector arrows
            sb.append(String.format("<line x1='195' y1='%d' x2='242' y2='%d' stroke='#94a3b8' stroke-width='1.5' marker-end='url(#arrow)'/>", cy, cy));
            sb.append(String.format("<line x1='445' y1='%d' x2='487' y2='%d' stroke='#94a3b8' stroke-width='1.5' marker-end='url(#arrow)'/>", cy, cy));
            sb.append(String.format("<line x1='660' y1='%d' x2='700' y2='%d' stroke='#94a3b8' stroke-width='1.5' marker-end='url(#arrow)'/>", cy, cy));

            drawNode(sb, 5, y, 190, 32, "#eff6ff", "#93c5fd", "#1e3a8a", clauseNode);
            drawNode(sb, 248, y, 197, 32, "#f8fafc", "#cbd5e1", "#334155", ruleNode);
            drawNode(sb, 493, y, 167, 32, verdictColor + "18", verdictColor, verdictColor, verdictNode);
            drawNode(sb, 706, y, 208, 32, "#f0fdf4", "#86efac", "#166534", evNode);
        }

        sb.append("</svg>");
        if (links.size() > 8) {
            sb.append("<div style='font-size:0.78rem;color:var(--lumo-secondary-text-color);margin-top:0.4rem;'>Showing top 8 of ")
                    .append(links.size()).append(" lineage links (full details in grid below).</div>");
        }
        sb.append("</div>");
        return new Html(sb.toString());
    }

    private static void drawNode(StringBuilder sb, int x, int y, int w, int h,
                                 String fill, String stroke, String textColor, String label) {
        sb.append(String.format(
                "<rect x='%d' y='%d' width='%d' height='%d' rx='6' fill='%s' stroke='%s' stroke-width='1.2'/>",
                x, y, w, h, fill, stroke));
        sb.append(String.format(
                "<text x='%d' y='%d' text-anchor='middle' font-size='10.5' font-weight='600' fill='%s'>%s</text>",
                x + w / 2, y + 20, textColor, esc(label)));
    }

    private static String statusColor(String status) {
        if (status == null) return "#475569";
        return switch (status) {
            case "VERIFIED_COMPLIANT" -> "#16a34a";
            case "VERIFIED_NON_COMPLIANT", "CRITICAL" -> "#dc2626";
            case "MISSING_EVIDENCE", "PARTIALLY_COMPLIANT" -> "#d97706";
            case "NEEDS_MANUAL_REVIEW" -> "#7c3aed";
            default -> "#475569";
        };
    }

    private static String resolveColor(String key, Map<String, String> overrides, int idx) {
        if (overrides != null && overrides.containsKey(key)) {
            return overrides.get(key);
        }
        return PALETTE.get(idx % PALETTE.size());
    }

    private static String formatLabel(String raw) {
        return raw == null ? "-" : raw.replace('_', ' ');
    }

    private static String truncate(String s, int max) {
        if (s == null) return "-";
        return s.length() <= max ? s : s.substring(0, max - 1) + "...";
    }

    private static String esc(String raw) {
        if (raw == null) return "";
        return raw.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
