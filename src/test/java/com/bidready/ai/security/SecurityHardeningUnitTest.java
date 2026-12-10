package com.bidready.ai.security;

import com.bidready.ai.audit.service.AuditEventService;
import com.bidready.ai.auth.repository.UserRepository;
import com.bidready.ai.auth.security.AuthRateLimitFilter;
import com.bidready.ai.auth.security.AuthRateLimiterService;
import com.bidready.ai.auth.security.TotpMfaService;
import com.bidready.ai.config.ProdSecurityValidator;
import com.bidready.ai.document.processing.MalwareScanHook;
import com.bidready.ai.document.processing.SignatureAndClamAvMalwareScanner;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * Pure unit tests verifying TOTP MFA, auth sliding-window rate limiting, upload malware/active-PDF scanning,
 * and production fail-fast secret validation without requiring a live PostgreSQL instance.
 */
class SecurityHardeningUnitTest {

    @Test
    void totpGeneratesBase32SecretAndVerifiesValidCodeRejectingTampered() {
        TotpMfaService totp = new TotpMfaService(mock(UserRepository.class), mock(AuditEventService.class));
        String secret = totp.generateBase32Secret();
        assertTrue(secret.length() >= 32);
        assertTrue(secret.matches("^[A-Z2-7]+$"));

        String validCode = totp.generateCurrentCode(secret);
        assertEquals(6, validCode.length());
        assertTrue(totp.verifyCode(secret, validCode, Instant.now()));

        String wrongCode = "000000".equals(validCode) ? "111111" : "000000";
        assertFalse(totp.verifyCode(secret, wrongCode, Instant.now()));
        assertFalse(totp.verifyCode(secret, "not-digits", Instant.now()));
        assertFalse(totp.verifyCode(secret, null, Instant.now()));
    }

    @Test
    void authRateLimitFilterAllowsWithinBudgetAndReturns429WhenExceeded() throws Exception {
        AuthRateLimiterService limiter = new AuthRateLimiterService(2);
        AuthRateLimitFilter filter = new AuthRateLimitFilter(limiter);

        for (int i = 0; i < 2; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/login");
            req.setRemoteAddr("10.0.0.42");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, new MockFilterChain());
            assertEquals(200, res.getStatus());
        }

        MockHttpServletRequest blockedReq = new MockHttpServletRequest("POST", "/api/auth/login");
        blockedReq.setRemoteAddr("10.0.0.42");
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();
        filter.doFilter(blockedReq, blockedRes, new MockFilterChain());

        assertEquals(429, blockedRes.getStatus());
        assertEquals("60", blockedRes.getHeader("Retry-After"));
        assertTrue(blockedRes.getContentAsString().contains("Too many authentication attempts"));

        // Non-auth GET endpoints are not throttled by this filter
        MockHttpServletRequest getReq = new MockHttpServletRequest("GET", "/api/auth/login");
        getReq.setRemoteAddr("10.0.0.42");
        MockHttpServletResponse getRes = new MockHttpServletResponse();
        filter.doFilter(getReq, getRes, new MockFilterChain());
        assertEquals(200, getRes.getStatus());
    }

    @Test
    void malwareScannerQuarantinesEicarExecutablesAndActivePdfContent() {
        SignatureAndClamAvMalwareScanner scanner = new SignatureAndClamAvMalwareScanner("", 3310, 1000);

        byte[] eicar = "X5O!P%@AP[4\\PZX54(P^)7CC)7}$EICAR-STANDARD-ANTIVIRUS-TEST-FILE!$H+H*"
                .getBytes(StandardCharsets.US_ASCII);
        MalwareScanHook.ScanOutcome eicarOutcome = scanner.scan(eicar, "text/plain", "eicar.txt");
        assertEquals(MalwareScanHook.ScanStatus.QUARANTINED, eicarOutcome.status());

        byte[] disguisedExe = new byte[]{'M', 'Z', 0x00, 0x01, 0x02, 0x03};
        MalwareScanHook.ScanOutcome exeOutcome = scanner.scan(disguisedExe, "application/pdf", "fake.pdf");
        assertEquals(MalwareScanHook.ScanStatus.QUARANTINED, exeOutcome.status());

        byte[] activePdf = "%PDF-1.4\n1 0 obj << /Type /Action /S /JavaScript /JS (app.alert(1)) >> endobj"
                .getBytes(StandardCharsets.ISO_8859_1);
        MalwareScanHook.ScanOutcome jsPdfOutcome = scanner.scan(activePdf, "application/pdf", "script.pdf");
        assertEquals(MalwareScanHook.ScanStatus.QUARANTINED, jsPdfOutcome.status());

        byte[] benignPdf = "%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\n%%EOF"
                .getBytes(StandardCharsets.ISO_8859_1);
        MalwareScanHook.ScanOutcome cleanOutcome = scanner.scan(benignPdf, "application/pdf", "gst.pdf");
        assertEquals(MalwareScanHook.ScanStatus.CLEAN, cleanOutcome.status());
    }

    @Test
    void prodSecurityValidatorRejectsWeakOrDefaultSecrets() {
        ProdSecurityValidator weakJwt = new ProdSecurityValidator(
                "bidready-dev-only-jwt-secret-change-this-in-production-32bytes",
                "StrongProdDbPass!987");
        assertThrows(IllegalStateException.class, () -> weakJwt.run(new DefaultApplicationArguments()));

        ProdSecurityValidator shortJwt = new ProdSecurityValidator("too-short", "StrongProdDbPass!987");
        assertThrows(IllegalStateException.class, () -> shortJwt.run(new DefaultApplicationArguments()));

        ProdSecurityValidator devDbPass = new ProdSecurityValidator(
                "0123456789abcdef0123456789abcdef_prod_secret",
                "bidready_dev_pass");
        assertThrows(IllegalStateException.class, () -> devDbPass.run(new DefaultApplicationArguments()));

        ProdSecurityValidator strong = new ProdSecurityValidator(
                "0123456789abcdef0123456789abcdef_prod_secret",
                "StrongProdDbPass!987");
        assertDoesNotThrow(() -> strong.run(new DefaultApplicationArguments()));
    }
}
