package tech.kayys.numou.deal.persistence.jdbc;

import org.flywaydb.core.Flyway;
import javax.sql.DataSource;
import java.util.Objects;

/** Explicit, opt-in schema migration entry point for the JDBC persistence adapter. */
public final class JdbcSchemaMigrator {
 private final DataSource dataSource;
 public JdbcSchemaMigrator(DataSource dataSource) { this.dataSource=Objects.requireNonNull(dataSource); }
 public void migrate() {
  Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
 }
}
