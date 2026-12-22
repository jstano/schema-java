package com.stano.schema.genmigration;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.stano.schema.model.DatabaseType;
import java.sql.Connection;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.JdbcDatabaseContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@DisplayName("Migrations on a PostgreSQL server")
@Testcontainers(disabledWithoutDocker = true)
class PostgreSQLMigrationContainerTest extends MigrationContainerTestBase {

  @Container
  private static final PostgreSQLContainer SERVER = new PostgreSQLContainer("postgres:17");

  @Override
  protected JdbcDatabaseContainer<?> container() {
    return SERVER;
  }

  @Override
  protected DatabaseType databaseType() {
    return DatabaseType.POSTGRESQL;
  }

  @Override
  protected List<String> batches(String script) {
    // The driver runs a whole script, dollar-quoted blocks included.
    return List.of(script);
  }

  @Override
  protected String databaseUrl(String database) {
    return SERVER.getJdbcUrl().replace("/" + SERVER.getDatabaseName(), "/" + database);
  }

  @Test
  @DisplayName("creates uuidv7() when adding a uuid default to a database that lacks it")
  void createsMissingUuidFunction() throws Exception {
    try (Connection connection = newDatabase("no_uuid_function")) {
      execute(
          connection,
          "create table Account (ID serial primary key, Name varchar(50) not null,"
              + " Flag boolean not null default true)");
      execute(connection, "insert into Account (Name) values ('a')");

      run(connection, migration(load("defaults-v1"), load("defaults-v2")));

      assertEquals(1, count(connection, "Account where Token is not null"));
    }
  }
}
