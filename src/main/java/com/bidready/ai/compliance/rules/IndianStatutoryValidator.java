package com.bidready.ai.compliance.rules;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Real deterministic Indian statutory identifier validator & structural decoder:
 * - GSTIN: official 38 State/UT codes + embedded PAN + Mod-36 check-digit verification
 * - PAN: regex + 4th-character entity classification (Company, Firm/LLP, Individual, Trust, Govt)
 * - Udyam: UDYAM-XX-00-0000000 validated against Indian State/UT codes
 * - CIN (MCA21): 21-character corporate identity parser (Listing, NIC, State, Year, Class, ROC)
 */
public final class IndianStatutoryValidator {

    private static final String MOD36_CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final Pattern PAN_RX = Pattern.compile("^[A-Z]{5}[0-9]{4}[A-Z]$");
    private static final Pattern GSTIN_RX = Pattern.compile("^([0-9]{2})([A-Z]{5}[0-9]{4}[A-Z])([1-9A-Z])Z([0-9A-Z])$");
    private static final Pattern UDYAM_RX = Pattern.compile("^UDYAM-([A-Z]{2})-(\\d{2})-(\\d{7})$");
    private static final Pattern CIN_RX = Pattern.compile("^([LU])(\\d{5})([A-Z]{2})(\\d{4})([A-Z]{3})(\\d{6})$");

    private static final Map<String, String> GST_STATE_CODES = Map.ofEntries(
            Map.entry("01", "Jammu & Kashmir"), Map.entry("02", "Himachal Pradesh"),
            Map.entry("03", "Punjab"), Map.entry("04", "Chandigarh"),
            Map.entry("05", "Uttarakhand"), Map.entry("06", "Haryana"),
            Map.entry("07", "Delhi"), Map.entry("08", "Rajasthan"),
            Map.entry("09", "Uttar Pradesh"), Map.entry("10", "Bihar"),
            Map.entry("11", "Sikkim"), Map.entry("12", "Arunachal Pradesh"),
            Map.entry("13", "Nagaland"), Map.entry("14", "Manipur"),
            Map.entry("15", "Mizoram"), Map.entry("16", "Tripura"),
            Map.entry("17", "Meghalaya"), Map.entry("18", "Assam"),
            Map.entry("19", "West Bengal"), Map.entry("20", "Jharkhand"),
            Map.entry("21", "Odisha"), Map.entry("22", "Chhattisgarh"),
            Map.entry("23", "Madhya Pradesh"), Map.entry("24", "Gujarat"),
            Map.entry("25", "Daman & Diu (Legacy)"), Map.entry("26", "Dadra & Nagar Haveli and Daman & Diu"),
            Map.entry("27", "Maharashtra"), Map.entry("28", "Andhra Pradesh (Pre-division)"),
            Map.entry("29", "Karnataka"), Map.entry("30", "Goa"),
            Map.entry("31", "Lakshadweep"), Map.entry("32", "Kerala"),
            Map.entry("33", "Tamil Nadu"), Map.entry("34", "Puducherry"),
            Map.entry("35", "Andaman & Nicobar Islands"), Map.entry("36", "Telangana"),
            Map.entry("37", "Andhra Pradesh"), Map.entry("38", "Ladakh"),
            Map.entry("97", "Other Territory"), Map.entry("99", "Centre Jurisdiction")
    );

    private static final Set<String> INDIAN_STATE_ABBR = Set.of(
            "AN", "AP", "AR", "AS", "BR", "CG", "CH", "DD", "DL", "DN", "GA", "GJ",
            "HP", "HR", "JH", "JK", "KA", "KL", "LA", "LD", "MH", "ML", "MN", "MP",
            "MZ", "NL", "OD", "OR", "PB", "PY", "RJ", "SK", "TN", "TR", "TS", "UK",
            "UP", "WB"
    );

    private static final Map<Character, String> PAN_ENTITY_TYPES = Map.ofEntries(
            Map.entry('C', "Company"),
            Map.entry('P', "Individual / Sole Proprietor"),
            Map.entry('F', "Partnership Firm / LLP"),
            Map.entry('H', "Hindu Undivided Family (HUF)"),
            Map.entry('T', "Trust"),
            Map.entry('A', "Association of Persons (AOP)"),
            Map.entry('B', "Body of Individuals (BOI)"),
            Map.entry('G', "Government Agency / Department"),
            Map.entry('L', "Local Authority"),
            Map.entry('J', "Artificial Juridical Person")
    );

    private IndianStatutoryValidator() {
    }

    public static ValidationOutcome validatePan(String raw) {
        if (raw == null || raw.isBlank()) {
            return ValidationOutcome.fail("PAN is blank.");
        }
        String pan = raw.trim().toUpperCase(Locale.ROOT);
        if (!PAN_RX.matcher(pan).matches()) {
            return ValidationOutcome.fail("Invalid PAN format '" + pan + "' (expected 5 letters, 4 digits, 1 check letter).");
        }
        char holderCode = pan.charAt(3);
        String holderType = PAN_ENTITY_TYPES.get(holderCode);
        if (holderType == null) {
            return ValidationOutcome.fail("Invalid PAN 4th-character entity code '" + holderCode + "'.");
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("pan", pan);
        meta.put("entityTypeCode", String.valueOf(holderCode));
        meta.put("entityType", holderType);
        return new ValidationOutcome(true, "PAN structurally verified (" + holderType + ").", meta);
    }

    public static ValidationOutcome validateGstin(String raw) {
        if (raw == null || raw.isBlank()) {
            return ValidationOutcome.fail("GSTIN is blank.");
        }
        String gstin = raw.trim().toUpperCase(Locale.ROOT);
        Matcher m = GSTIN_RX.matcher(gstin);
        if (!m.matches()) {
            return ValidationOutcome.fail("Invalid 15-character GSTIN format '" + gstin + "'.");
        }
        String stateCode = m.group(1);
        String stateName = GST_STATE_CODES.get(stateCode);
        if (stateName == null) {
            return ValidationOutcome.fail("Unknown GSTIN state/UT code '" + stateCode + "'.");
        }
        String embeddedPan = m.group(2);
        char expectedCheck = computeGstinMod36CheckDigit(gstin.substring(0, 14));
        char actualCheck = gstin.charAt(14);
        if (expectedCheck != actualCheck) {
            return ValidationOutcome.fail(
                    "GSTIN Mod-36 check digit mismatch on '" + gstin + "' (expected '" + expectedCheck + "', got '" + actualCheck + "').");
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("gstin", gstin);
        meta.put("stateCode", stateCode);
        meta.put("stateName", stateName);
        meta.put("embeddedPan", embeddedPan);
        meta.put("mod36ChecksumValid", true);
        return new ValidationOutcome(true,
                "GSTIN Mod-36 checksum & state code verified (" + stateCode + " - " + stateName + ").", meta);
    }

    public static ValidationOutcome validateUdyam(String raw) {
        if (raw == null || raw.isBlank()) {
            return ValidationOutcome.fail("Udyam Registration Number is blank.");
        }
        String udyam = raw.trim().toUpperCase(Locale.ROOT);
        Matcher m = UDYAM_RX.matcher(udyam);
        if (!m.matches()) {
            return ValidationOutcome.fail("Invalid Udyam format '" + udyam + "' (expected UDYAM-XX-00-0000000).");
        }
        String stateAbbr = m.group(1);
        if (!INDIAN_STATE_ABBR.contains(stateAbbr)) {
            return ValidationOutcome.fail("Unrecognized Indian State/UT code '" + stateAbbr + "' in Udyam number.");
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("udyamNumber", udyam);
        meta.put("stateAbbreviation", stateAbbr);
        meta.put("districtCode", m.group(2));
        return new ValidationOutcome(true,
                "Udyam registration format & State code (" + stateAbbr + ") verified.", meta);
    }

    public static ValidationOutcome validateCin(String raw) {
        if (raw == null || raw.isBlank()) {
            return ValidationOutcome.fail("CIN is blank.");
        }
        String cin = raw.trim().toUpperCase(Locale.ROOT);
        Matcher m = CIN_RX.matcher(cin);
        if (!m.matches()) {
            return ValidationOutcome.fail("Invalid 21-character MCA21 CIN format '" + cin + "'.");
        }
        String stateAbbr = m.group(3);
        if (!INDIAN_STATE_ABBR.contains(stateAbbr)) {
            return ValidationOutcome.fail("Unrecognized ROC State code '" + stateAbbr + "' in CIN.");
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("cin", cin);
        meta.put("listingStatus", "L".equals(m.group(1)) ? "Listed" : "Unlisted");
        meta.put("nicIndustryCode", m.group(2));
        meta.put("stateCode", stateAbbr);
        meta.put("incorporationYear", m.group(4));
        meta.put("companyClass", m.group(5));
        meta.put("rocRegistrationNumber", m.group(6));
        return new ValidationOutcome(true,
                "MCA21 CIN decoded (" + meta.get("listingStatus") + " " + m.group(5)
                        + ", State " + stateAbbr + ", Inc. " + m.group(4) + ").", meta);
    }

    public static char computeGstinMod36CheckDigit(String first14Upper) {
        int sum = 0;
        for (int i = 0; i < 14; i++) {
            int code = MOD36_CHARS.indexOf(first14Upper.charAt(i));
            int factor = (i % 2 == 0) ? 1 : 2;
            int prod = code * factor;
            sum += (prod / 36) + (prod % 36);
        }
        int checkIndex = (36 - (sum % 36)) % 36;
        return MOD36_CHARS.charAt(checkIndex);
    }

    public record ValidationOutcome(boolean valid, String message, Map<String, Object> details) {
        static ValidationOutcome fail(String msg) {
            return new ValidationOutcome(false, msg, Map.of("valid", false));
        }
    }
}
