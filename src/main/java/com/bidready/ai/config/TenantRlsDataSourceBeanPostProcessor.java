package com.bidready.ai.config;

import com.bidready.ai.auth.domain.RoleName;
import com.bidready.ai.auth.security.BidReadyUserPrincipal;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

/**
 * Binds PostgreSQL session GUCs (bidready.bypass_rls & bidready.current_org_id) on every borrowed
 * JDBC connection so PostgreSQL Row-Level Security (RLS) enforces bidder tenant boundaries directly
 * at the database engine layer.
 */
@Component
public class TenantRlsDataSourceBeanPostProcessor implements BeanPostProcessor {

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        if (bean instanceof DataSource ds && !(bean instanceof RlsBindingDataSource)) {
            return new RlsBindingDataSource(ds);
        }
        return bean;
    }

    static final class RlsBindingDataSource extends DelegatingDataSource {

        RlsBindingDataSource(DataSource targetDataSource) {
            super(targetDataSource);
        }

        @Override
        public Connection getConnection() throws SQLException {
            Connection conn = super.getConnection();
            applyRlsSessionContext(conn);
            return conn;
        }

        @Override
        public Connection getConnection(String username, String password) throws SQLException {
            Connection conn = super.getConnection(username, password);
            applyRlsSessionContext(conn);
            return conn;
        }

        private void applyRlsSessionContext(Connection conn) {
            boolean bypass = true;
            String orgId = "";

            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof BidReadyUserPrincipal principal) {
                boolean privileged = principal.hasRole(RoleName.SYSTEM_ADMIN)
                        || principal.hasRole(RoleName.PROCUREMENT_OFFICER)
                        || principal.hasRole(RoleName.VERIFICATION_ANALYST)
                        || principal.hasRole(RoleName.AUDITOR);
                if (!privileged && principal.getOrganizationId() != null) {
                    bypass = false;
                    orgId = principal.getOrganizationId().toString();
                }
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT set_config('bidready.bypass_rls', ?, false), set_config('bidready.current_org_id', ?, false)")) {
                ps.setString(1, Boolean.toString(bypass));
                ps.setString(2, orgId);
                ps.execute();
            } catch (SQLException ignored) {
                // Non-PostgreSQL datasources or closed bootstrap connections safely skip GUC binding
            }
        }
    }
}
