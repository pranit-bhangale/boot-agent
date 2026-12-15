package com.boot.authorization.client.internal;

import com.boot.authorization.client.api.ClientCatalogPort;
import com.boot.authorization.client.api.RegisteredClientDescriptor;
import com.boot.authorization.shared.api.AuthServerProperties.ClientSpec;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * PostgreSQL-backed {@link ClientCatalogPort} querying {@code boot_oauth2_client_policy}
 * and synchronizing validated resource-server and client policies on startup.
 */
@Service
class ConfiguredClientCatalog implements ClientCatalogPort {

    private static final String SELECT_POLICY_SQL = """
            SELECT client_id, tenant_id, audiences, roles
            FROM boot_oauth2_client_policy
            WHERE client_id = ?
            """;

    private static final String UPDATE_RESOURCE_SERVER_SQL = """
            UPDATE boot_oauth2_resource_server
            SET scope_prefix = ?, updated_at = CURRENT_TIMESTAMP
            WHERE resource_server_id = ?
            """;

    private static final String INSERT_RESOURCE_SERVER_SQL = """
            INSERT INTO boot_oauth2_resource_server (resource_server_id, scope_prefix, updated_at)
            VALUES (?, ?, CURRENT_TIMESTAMP)
            """;

    private static final String UPDATE_CLIENT_POLICY_SQL = """
            UPDATE boot_oauth2_client_policy
            SET tenant_id = ?, audiences = ?, roles = ?, updated_at = CURRENT_TIMESTAMP
            WHERE client_id = ?
            """;

    private static final String INSERT_CLIENT_POLICY_SQL = """
            INSERT INTO boot_oauth2_client_policy (client_id, tenant_id, audiences, roles, updated_at)
            VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)
            """;

    private final JdbcOperations jdbcOperations;

    ConfiguredClientCatalog(JdbcOperations jdbcOperations) {
        this.jdbcOperations = jdbcOperations;
    }

    @Override
    public Optional<RegisteredClientDescriptor> findByClientId(String clientId) {
        if (clientId == null || clientId.isBlank()) {
            return Optional.empty();
        }
        List<RegisteredClientDescriptor> results = this.jdbcOperations.query(
                SELECT_POLICY_SQL,
                ConfiguredClientCatalog::mapDescriptor,
                clientId
        );
        return results.isEmpty() ? Optional.empty() : Optional.of(results.getFirst());
    }

    void upsertResourceServer(String resourceServerId, String scopePrefix) {
        int updated = this.jdbcOperations.update(UPDATE_RESOURCE_SERVER_SQL, scopePrefix, resourceServerId);
        if (updated == 0) {
            this.jdbcOperations.update(INSERT_RESOURCE_SERVER_SQL, resourceServerId, scopePrefix);
        }
    }

    void upsertClientPolicy(String clientId, ClientSpec spec) {
        String audiences = String.join(",", spec.audiences());
        String roles = String.join(",", spec.roles());
        int updated = this.jdbcOperations.update(UPDATE_CLIENT_POLICY_SQL, spec.tenantId(), audiences, roles, clientId);
        if (updated == 0) {
            this.jdbcOperations.update(INSERT_CLIENT_POLICY_SQL, clientId, spec.tenantId(), audiences, roles);
        }
    }

    private static RegisteredClientDescriptor mapDescriptor(ResultSet rs, int rowNum) throws SQLException {
        return RegisteredClientDescriptor.builder()
                .clientId(rs.getString("client_id"))
                .tenantId(rs.getString("tenant_id"))
                .audiences(List.copyOf(StringUtils.commaDelimitedListToSet(rs.getString("audiences"))))
                .roles(List.copyOf(StringUtils.commaDelimitedListToSet(rs.getString("roles"))))
                .build();
    }
}
