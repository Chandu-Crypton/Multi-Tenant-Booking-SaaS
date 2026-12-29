package com.booking.tenant;

import org.springframework.jdbc.datasource.DelegatingDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;

/**
 * Wraps the pooled {@link DataSource} and binds PostgreSQL's transaction-local
 * {@code app.tenant_id} setting via {@code set_config('app.tenant_id', ?, true)}
 * (equivalent to {@code SET LOCAL app.tenant_id = ...}).
 *
 * <p>CRITICAL: We always use {@code is_local = true} so the setting is strictly
 * scoped to the current transaction and can never leak across pooled HikariCP
 * connections. When {@link TenantContext} is empty, we explicitly clear
 * {@code app.tenant_id} to empty string so RLS policies fail closed.</p>
 */
public class TenantAwareDataSource extends DelegatingDataSource {

    public static final String TENANT_SETTING_KEY = "app.tenant_id";

    public TenantAwareDataSource(DataSource targetDataSource) {
        super(targetDataSource);
    }

    @Override
    public Connection getConnection() throws SQLException {
        Connection connection = super.getConnection();
        applyTenantSetting(connection);
        return connection;
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        Connection connection = super.getConnection(username, password);
        applyTenantSetting(connection);
        return connection;
    }

    public static void applyTenantSetting(Connection connection) throws SQLException {
        // Only meaningful when autoCommit is false (or inside an active transaction).
        // With Hikari auto-commit=false, set_config(..., true) stays local to the txn.
        UUID tenantId = TenantContext.getTenantId();
        String value = tenantId != null ? tenantId.toString() : "";
        try (PreparedStatement ps = connection.prepareStatement("SELECT set_config(?, ?, true)")) {
            ps.setString(1, TENANT_SETTING_KEY);
            ps.setString(2, value);
            ps.execute();
        }
    }
}
