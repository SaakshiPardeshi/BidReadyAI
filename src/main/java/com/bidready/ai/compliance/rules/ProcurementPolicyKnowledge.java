package com.bidready.ai.compliance.rules;

/**
 * Authoritative Government of India public procurement policy reference clauses
 * (General Financial Rules 2017 & DPIIT Public Procurement Make in India Order).
 */
public final class ProcurementPolicyKnowledge {

    private ProcurementPolicyKnowledge() {
    }

    public static final String GFR_RULE_149 =
            "GFR 2017 Rule 149: Procurement of common-use goods & services by Ministries/Departments/PSUs is mandated through Government e-Marketplace (GeM).";

    public static final String GFR_RULE_170_173 =
            "GFR 2017 Rules 170 & 173: MSEs (Udyam) and DPIIT-recognized Startups qualify for Bid Security (EMD) exemptions and conditional prior-turnover/experience relaxations subject to quality & technical compliance.";

    public static final String DPIIT_PPP_MII =
            "DPIIT PPP-MII Order (P-45021/2/2017-PP (BE-II)): Class-I Local Supplier requires >= 50% local content; Class-II Local Supplier requires >= 20% and < 50% local content.";

    public static String combinedPolicyContext() {
        return "[POLICY REFERENCE | GFR 2017 & DPIIT MII]:\n- "
                + GFR_RULE_149 + "\n- "
                + GFR_RULE_170_173 + "\n- "
                + DPIIT_PPP_MII;
    }
}
