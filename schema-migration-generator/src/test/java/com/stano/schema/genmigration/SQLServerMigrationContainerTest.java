package com.stano.schema.genmigration;

import com.stano.schema.model.DatabaseType;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.testcontainers.containers.JdbcDatabaseContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mssqlserver.MSSQLServerContainer;

@DisplayName("Migrations on a SQL Server server")
@Testcontainers(disabledWithoutDocker = true)
class SQLServerMigrationContainerTest extends MigrationContainerTestBase {

  @Container
  private static final MSSQLServerContainer SERVER =
      new MSSQLServerContainer("mcr.microsoft.com/mssql/server:2022-latest").acceptLicense();

  @Override
  protected JdbcDatabaseContainer<?> container() {
    return SERVER;
  }

  @Override
  protected DatabaseType databaseType() {
    return DatabaseType.SQL_SERVER;
  }

  @Override
  protected List<String> batches(String script) {
    return List.of(script.split("(?mi)^\\s*GO\\s*$"));
  }

  @Override
  protected String databaseUrl(String database) {
    return SERVER.getJdbcUrl() + ";databaseName=" + database;
  }
}
