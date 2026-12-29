package tech.kayys.numou.deal.persistence.jdbc;

import java.sql.Connection;
import java.sql.SQLException;

/** Shares one connection across all JDBC adapters participating in a use-case transaction. */
final class JdbcConnectionContext {
    private static final ThreadLocal<Connection> CURRENT = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> ROLLBACK_ONLY = ThreadLocal.withInitial(() -> false);
    private JdbcConnectionContext() {}
    static Connection current() {
        Connection connection = CURRENT.get();
        if (connection == null) throw new IllegalStateException("JDBC adapter called outside TransactionBoundary");
        return connection;
    }
    static Connection bind(Connection connection) {
        Connection previous = CURRENT.get();
        CURRENT.set(connection);
        ROLLBACK_ONLY.set(false);
        return previous;
    }
    static void restore(Connection previous) {
        if (previous == null) { CURRENT.remove(); ROLLBACK_ONLY.remove(); }
        else CURRENT.set(previous);
    }
    static void markRollbackOnly() { ROLLBACK_ONLY.set(true); }
    static boolean isRollbackOnly() { return ROLLBACK_ONLY.get(); }
    static void tenantScope(String tenantId) throws SQLException {
        try (var statement = current().prepareStatement("SELECT set_config('app.tenant_id', ?, true)")) {
            statement.setString(1, tenantId);
            statement.execute();
        }
    }
}