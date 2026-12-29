package tech.kayys.numou.deal.persistence.jdbc;

import tech.kayys.numou.deal.application.port.out.TransactionBoundary;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;

/** JDBC transaction adapter. Nested calls join the current transaction. */
public final class JdbcTransactionBoundary implements TransactionBoundary {
    private final DataSource dataSource;
    public JdbcTransactionBoundary(DataSource dataSource) { this.dataSource = Objects.requireNonNull(dataSource); }

    @Override public <T> T execute(Work<T> work) {
        Objects.requireNonNull(work, "work");
        Connection joined = currentOrNull();
        if (joined != null) {
            try { return work.run(); }
            catch (RuntimeException | Error failure) {
                JdbcConnectionContext.markRollbackOnly();
                throw failure;
            }
        }
        try (Connection connection = dataSource.getConnection()) {
            boolean previousAutoCommit = connection.getAutoCommit();
            int previousIsolation = connection.getTransactionIsolation();
            Connection previous = JdbcConnectionContext.bind(connection);
            try {
                connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
                connection.setAutoCommit(false);
                T result = work.run();
                if (JdbcConnectionContext.isRollbackOnly())
                    throw new IllegalStateException("Transaction was marked rollback-only by a nested operation");
                connection.commit();
                return result;
            } catch (RuntimeException | Error failure) {
                rollback(connection, failure);
                throw failure;
            } catch (Exception failure) {
                rollback(connection, failure);
                throw new JdbcPersistenceException("Deal transaction failed", failure);
            } finally {
                JdbcConnectionContext.restore(previous);
                try {
                    connection.setAutoCommit(previousAutoCommit);
                    connection.setTransactionIsolation(previousIsolation);
                } catch (SQLException ignored) { /* closing the connection is the final cleanup */ }
            }
        } catch (SQLException failure) {
            throw new JdbcPersistenceException("Unable to acquire Deal database connection", failure);
        }
    }
    private static Connection currentOrNull() {
        try { return JdbcConnectionContext.current(); }
        catch (IllegalStateException absent) { return null; }
    }
    private static void rollback(Connection connection, Throwable original) {
        try { connection.rollback(); } catch (SQLException rollbackFailure) { original.addSuppressed(rollbackFailure); }
    }
}