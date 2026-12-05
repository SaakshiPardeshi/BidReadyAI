package com.bidready.ai.auth.security;

import com.bidready.ai.audit.service.AuditEventService;
import com.bidready.ai.auth.domain.User;
import com.bidready.ai.auth.repository.UserRepository;
import com.bidready.ai.common.ResourceNotFoundException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;

/**
 * RFC 6238 Time-based One-Time Password (TOTP) 2FA service (6 digits, 30s period, HMAC-SHA1).
 * Compatible with Google Authenticator, Microsoft Authenticator, and Authy.
 */
@Service
public class TotpMfaService {

    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final int[] BASE32_LOOKUP = new int[128];
    private static final int SECRET_BYTES = 20;
    private static final int TIME_STEP_SECONDS = 30;
    private static final int DIGITS = 6;
    private static final int ALLOWED_DRIFT_WINDOWS = 1;

    static {
        Arrays.fill(BASE32_LOOKUP, -1);
        for (int i = 0; i < BASE32_ALPHABET.length(); i++) {
            BASE32_LOOKUP[BASE32_ALPHABET.charAt(i)] = i;
        }
    }

    private final SecureRandom secureRandom = new SecureRandom();
    private final UserRepository userRepository;
    private final AuditEventService auditEventService;

    public TotpMfaService(UserRepository userRepository, AuditEventService auditEventService) {
        this.userRepository = userRepository;
        this.auditEventService = auditEventService;
    }

    @Transactional
    public MfaSetupPayload initiateSetup(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
        String secret = generateBase32Secret();
        user.setMfaSecret(secret);
        user.setMfaEnabled(false);
        userRepository.save(user);

        String issuer = "BidReadyAI";
        String label = URLEncoder.encode(issuer + ":" + user.getEmail(), StandardCharsets.UTF_8);
        String otpAuthUri = "otpauth://totp/" + label
                + "?secret=" + secret
                + "&issuer=" + URLEncoder.encode(issuer, StandardCharsets.UTF_8)
                + "&digits=" + DIGITS
                + "&period=" + TIME_STEP_SECONDS;
        return new MfaSetupPayload(secret, otpAuthUri, user.getEmail());
    }

    @Transactional
    public void enableMfa(UUID userId, String otpCode) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
        if (user.getMfaSecret() == null || user.getMfaSecret().isBlank()) {
            throw new IllegalStateException("Initiate MFA setup before enabling.");
        }
        if (!verifyCode(user.getMfaSecret(), otpCode, Instant.now())) {
            throw new BadCredentialsException("Invalid 6-digit authenticator code.");
        }
        user.setMfaEnabled(true);
        userRepository.save(user);
        auditEventService.recordWithActor(
                user.getId(), "SELF", "USER_MFA_ENABLED", "User", user.getId(),
                null, null, Map.of("email", user.getEmail()), "TOTP MFA enabled by user", null, null);
    }

    @Transactional
    public void disableMfa(UUID userId, String otpCode) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
        if (user.isMfaEnabled() && !verifyCode(user.getMfaSecret(), otpCode, Instant.now())) {
            throw new BadCredentialsException("Valid 6-digit authenticator code is required to disable MFA.");
        }
        user.setMfaEnabled(false);
        user.setMfaSecret(null);
        userRepository.save(user);
        auditEventService.recordWithActor(
                user.getId(), "SELF", "USER_MFA_DISABLED", "User", user.getId(),
                null, null, Map.of("email", user.getEmail()), "TOTP MFA disabled by user", null, null);
    }

    @Transactional(readOnly = true)
    public boolean verifyForUser(UUID userId, String otpCode) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
        if (!user.isMfaEnabled()) {
            return true;
        }
        return verifyCode(user.getMfaSecret(), otpCode, Instant.now());
    }

    public String generateBase32Secret() {
        byte[] bytes = new byte[SECRET_BYTES];
        secureRandom.nextBytes(bytes);
        return encodeBase32(bytes);
    }

    public boolean verifyCode(String base32Secret, String rawCode, Instant at) {
        if (base32Secret == null || base32Secret.isBlank() || rawCode == null) {
            return false;
        }
        String code = rawCode.trim().replaceAll("\\s+", "");
        if (!code.matches("\\d{" + DIGITS + "}")) {
            return false;
        }
        long currentStep = at.getEpochSecond() / TIME_STEP_SECONDS;
        byte[] key = decodeBase32(base32Secret);
        for (int offset = -ALLOWED_DRIFT_WINDOWS; offset <= ALLOWED_DRIFT_WINDOWS; offset++) {
            String expected = generateCodeForStep(key, currentStep + offset);
            if (MessageDigest.isEqual(
                    expected.getBytes(StandardCharsets.UTF_8),
                    code.getBytes(StandardCharsets.UTF_8))) {
                return true;
            }
        }
        return false;
    }

    public String generateCurrentCode(String base32Secret) {
        return generateCodeForStep(decodeBase32(base32Secret), Instant.now().getEpochSecond() / TIME_STEP_SECONDS);
    }

    private String generateCodeForStep(byte[] keyBytes, long step) {
        try {
            byte[] data = ByteBuffer.allocate(8).putLong(step).array();
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(keyBytes, "HmacSHA1"));
            byte[] hash = mac.doFinal(data);
            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);
            int otp = binary % 1_000_000;
            return String.format("%06d", otp);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to compute TOTP code", ex);
        }
    }

    private String encodeBase32(byte[] data) {
        StringBuilder sb = new StringBuilder();
        int buffer = 0;
        int bitsLeft = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                sb.append(BASE32_ALPHABET.charAt((buffer >> (bitsLeft - 5)) & 0x1F));
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            sb.append(BASE32_ALPHABET.charAt((buffer << (5 - bitsLeft)) & 0x1F));
        }
        return sb.toString();
    }

    private byte[] decodeBase32(String raw) {
        String normalized = raw.trim().toUpperCase().replaceAll("[=\\s-]", "");
        byte[] out = new byte[(normalized.length() * 5) / 8];
        int buffer = 0;
        int bitsLeft = 0;
        int idx = 0;
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (c >= BASE32_LOOKUP.length || BASE32_LOOKUP[c] < 0) {
                throw new IllegalArgumentException("Invalid Base32 character in MFA secret");
            }
            buffer = (buffer << 5) | BASE32_LOOKUP[c];
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                out[idx++] = (byte) ((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return Arrays.copyOf(out, idx);
    }

    public record MfaSetupPayload(String secret, String otpAuthUri, String email) {
    }
}
