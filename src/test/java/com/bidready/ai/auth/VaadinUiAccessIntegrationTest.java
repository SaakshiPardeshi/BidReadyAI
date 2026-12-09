package com.bidready.ai.auth;

import com.bidready.ai.auth.security.VaadinAuthSessionHelper;
import com.bidready.ai.ui.layout.MainAppLayout;
import com.bidready.ai.ui.views.DashboardView;
import com.bidready.ai.ui.views.LoginView;
import com.bidready.ai.ui.views.RegisterView;
import com.bidready.ai.ui.views.UserManagementView;
import com.vaadin.flow.server.auth.AccessAnnotationChecker;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.Principal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies Vaadin 25 UI access annotations on MainAppLayout & views, plus HTTP redirect & public registration.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class VaadinUiAccessIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private VaadinAuthSessionHelper sessionHelper;

    @Test
    void layoutAndRouteAccessRulesAlignAndRootRedirectsToLogin() throws Exception {
        AccessAnnotationChecker checker = new AccessAnnotationChecker();
        Principal officer = () -> "officer@bidready.local";

        assertTrue(checker.hasAccess(MainAppLayout.class, officer, role -> "PROCUREMENT_OFFICER".equals(role)),
                "MainAppLayout must allow authenticated users via @PermitAll");
        assertTrue(checker.hasAccess(DashboardView.class, officer, role -> "PROCUREMENT_OFFICER".equals(role)),
                "DashboardView must allow authenticated users");
        assertFalse(checker.hasAccess(UserManagementView.class, officer, role -> "PROCUREMENT_OFFICER".equals(role)),
                "UserManagementView must stay restricted to SYSTEM_ADMIN");
        assertTrue(checker.hasAccess(LoginView.class, null, role -> false),
                "LoginView must allow anonymous access");
        assertTrue(checker.hasAccess(RegisterView.class, null, role -> false),
                "RegisterView must allow anonymous access");

        HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
        HttpResponse<String> rootResp = client.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(302, rootResp.statusCode(), "Unauthenticated GET / should redirect to /login");
        assertTrue(rootResp.headers().firstValue("Location").orElse("").contains("/login"));

        String weakJson = """
                {
                  "fullName": "Weak Pass User",
                  "organizationName": "Test Org Pvt Ltd",
                  "email": "weak.%s@example.com",
                  "password": "abc12"
                }
                """.formatted(UUID.randomUUID().toString().substring(0, 6));
        HttpResponse<String> weakResp = client.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/register"))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(weakJson))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(400, weakResp.statusCode(), "Weak password missing special char must be rejected");

        String uniqueEmail = "newbidder." + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String regJson = """
                {
                  "fullName": "New Bidder User",
                  "organizationName": "Nova Smart Systems Pvt Ltd",
                  "email": "%s",
                  "password": "Ab1@x"
                }
                """.formatted(uniqueEmail);
        HttpResponse<String> regResp = client.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/register"))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(regJson))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(201, regResp.statusCode(), "Public registration should succeed with 201 Created");
        assertTrue(regResp.body().contains("\"accessToken\""));

        HttpResponse<String> dupResp = client.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/register"))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(regJson))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(409, dupResp.statusCode(), "Duplicate email registration should return 409 Conflict");
    }

    @Test
    void sessionHelperSupportsPasswordAndDirectSavedEmailLogin() {
        try {
            sessionHelper.authenticateAndRedirectToDashboard("admin@bidready.local", "Admin@12345");
            var auth = SecurityContextHolder.getContext().getAuthentication();
            assertNotNull(auth);
            assertTrue(auth.isAuthenticated());
            assertEquals("admin@bidready.local", auth.getName());

            SecurityContextHolder.clearContext();

            sessionHelper.authenticateDirectByEmail("officer@bidready.local");
            var directAuth = SecurityContextHolder.getContext().getAuthentication();
            assertNotNull(directAuth);
            assertTrue(directAuth.isAuthenticated());
            assertEquals("officer@bidready.local", directAuth.getName());
            assertTrue(directAuth.getAuthorities().stream()
                    .anyMatch(a -> "ROLE_PROCUREMENT_OFFICER".equals(a.getAuthority())));

            assertThrows(UsernameNotFoundException.class,
                    () -> sessionHelper.authenticateDirectByEmail("missing.user@bidready.local"));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
