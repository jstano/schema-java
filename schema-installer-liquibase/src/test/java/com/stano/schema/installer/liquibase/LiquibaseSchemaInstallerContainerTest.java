package com.stano.schema.installer.liquibase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.stano.schema.installer.schemacontext.DefaultSchemaContext;
import com.stano.schema.installer.schemacontext.SchemaContext;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@DisplayName("LiquibaseSchemaInstaller against PostgreSQL")
@Testcontainers(disabledWithoutDocker = true)
class LiquibaseSchemaInstallerContainerTest {

  @Container
  private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

  private static final String TABLE =
      "<table name=\"account\"><columns><column name=\"id\" type=\"int\"/></columns></table>";

  @TempDir Path tempDir;

  @Test
  @DisplayName("installs a schema, then retries an install that failed")
  void installsAndRetriesAFailedInstall() throws Exception {
    URL broken = schema("broken", TABLE + "<view name=\"v\">select nope from missing</view>");
    URL fixed = schema("fixed", TABLE);

    try (Connection connection = connect()) {
      execute(connection, "create database post_create");
    }

    String url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/post_create");
    try (Connection connection =
        DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword())) {
      assertThrows(LiquibaseRuntimeException.class, () -> install(connection, broken));

      install(connection, fixed);

      assertEquals(1, tableCount(connection, "account"));
    }
  }

  @Test
  @DisplayName("runs a failed post-create script again, without installing the schema again")
  void retriesAFailedPostCreateScript() throws Exception {
    SchemaContext context =
        new DefaultSchemaContext(schema("seeded", TABLE.replace("account", "seeded"))) {
          @Override
          public String getPostCreateScriptLocator(Connection connection) {
            return "post-create.sql";
          }
        };

    try (Connection connection = connect()) {
      execute(connection, "drop table if exists databaseupgradelog, databasechangelog");

      assertThrows(
          LiquibaseRuntimeException.class,
          () -> new LiquibaseSchemaInstaller().installSchema(connection, context));
      assertThrows(
          LiquibaseRuntimeException.class,
          () -> new LiquibaseSchemaInstaller().installSchema(connection, context));

      execute(connection, "create table seed_source (id int)");
      execute(connection, "insert into seed_source values (1)");
      new LiquibaseSchemaInstaller().installSchema(connection, context);
      new LiquibaseSchemaInstaller().installSchema(connection, context);

      try (Statement statement = connection.createStatement();
          ResultSet rs = statement.executeQuery("select count(*) from seeded")) {
        rs.next();
        assertEquals(1, rs.getInt(1));
      }
    }
  }

  private void execute(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }

  private void install(Connection connection, URL schema) {
    new LiquibaseSchemaInstaller().installSchema(connection, new DefaultSchemaContext(schema));
  }

  private URL schema(String name, String body) throws Exception {
    Path file = tempDir.resolve(name + ".xml");
    Files.writeString(
        file, "<database xmlns=\"http://stano.com/database\">" + body + "</database>");
    return file.toUri().toURL();
  }

  private Connection connect() throws SQLException {
    return DriverManager.getConnection(
        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
  }

  private int tableCount(Connection connection, String table) throws SQLException {
    try (Statement statement = connection.createStatement();
        ResultSet rs =
            statement.executeQuery(
                "select count(*) from information_schema.tables where table_name = '"
                    + table
                    + "'")) {
      rs.next();
      return rs.getInt(1);
    }
  }
}
