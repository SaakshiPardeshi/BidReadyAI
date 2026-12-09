package com.bidready.ai.ui.components;

import com.bidready.ai.audit.service.EvidenceLineageService.EvidenceLineageDto;
import com.vaadin.flow.component.Html;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SvgChartBuilderTest {

    @Test
    void buildsValidSingleRootSvgChartsAndHandlesEmptyData() {
        Html donut = SvgChartBuilder.donutChart("Status", Map.of("VERIFIED_COMPLIANT", 5L, "MISSING_EVIDENCE", 2L),
                Map.of("VERIFIED_COMPLIANT", "#16a34a"), "75%", "Avg");
        assertNotNull(donut);
        assertTrue(donut.getInnerHtml().contains("<svg"));

        Html bars = SvgChartBuilder.horizontalBarChart("Risks", Map.of("CRITICAL", 2L, "HIGH", 3L), "#dc2626", null);
        assertTrue(bars.getInnerHtml().contains("<svg"));

        Html gauge = SvgChartBuilder.scoreGaugeRing("Score", 75.0, true, "Blocked");
        assertTrue(gauge.getInnerHtml().contains("75.0%"));

        Html stacked = SvgChartBuilder.stackedDistributionBar("Cross-Checks", Map.of("EXACT_MATCH", 10L, "MATERIAL_INCONSISTENCY", 2L), Map.of());
        assertTrue(stacked.getInnerHtml().contains("Total: 12"));

        Html graph = SvgChartBuilder.evidenceLineageGraph(List.of(
                new EvidenceLineageDto(UUID.randomUUID(), "REQ-GST-01", "Active GSTIN", "Clause-2.1",
                        "Active GSTIN clause", "RULE_STATUTORY_ID_FORMAT", "1.1", "VERIFIED_COMPLIANT",
                        "GST_CERT", "GST Cert", 1, "abc123", "GSTIN", "27AABCA4821M1ZN", 1,
                        "MANUAL_VERIFICATION", "Valid GSTIN", Instant.now())
        ));
        assertTrue(graph.getInnerHtml().contains("REQ-GST-01"));

        // Empty states must still produce valid single-root HTML
        assertNotNull(SvgChartBuilder.donutChart("Empty", Map.of(), Map.of(), "0%", "Avg"));
        assertNotNull(SvgChartBuilder.horizontalBarChart("Empty", Map.of(), "#2563eb", null));
        assertNotNull(SvgChartBuilder.stackedDistributionBar("Empty", Map.of(), Map.of()));
        assertNotNull(SvgChartBuilder.evidenceLineageGraph(List.of()));
    }
}
