package com.stano.schema.installer.flyway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.stano.schema.installer.schemacontext.DefaultSchemaContext;
import com.stano.schema.installer.schemacontext.SchemaContext;
import com.stano.schema.model.DatabaseType;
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

@DisplayName("FlywaySchemaInstaller against PostgreSQL")
@Testcontainers(disabledWithoutDocker = true)
class FlywaySchemaInstallerContainerTest {

  @Container
  private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

  @TempDir Path tempDir;

  @Test
  @DisplayName("runs a failed post-create script again, without installing the schema again")
  void retriesAFailedPostCreateScript() throws Exception {
    Path file = tempDir.resolve("seeded.xml");
    Files.writeString(
        file,
        "<database xmlns=\"http://stano.com/database\"><table name=\"seeded\"><columns>"
            + "<column name=\"id\" type=\"int\"/></columns></table></database>");
    URL url = file.toUri().toURL();
    SchemaContext context =
        new DefaultSchemaContext(url) {
          @Override
          public String getPostCreateScriptLocator(Connection connection) {
            return "post-create.sql";
          }
        };

    try (Connection connection =
        DriverManager.getConnection(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
      assertThrows(
          FlywayRuntimeException.class,
          () -> new FlywaySchemaInstaller().installSchema(connection, context));
      assertThrows(
          FlywayRuntimeException.class,
          () -> new FlywaySchemaInstaller().installSchema(connection, context));

      execute(connection, "create table seed_source (id int)");
      execute(connection, "insert into seed_source values (1)");
      new FlywaySchemaInstaller().installSchema(connection, context);
      new FlywaySchemaInstaller().installSchema(connection, context);

      try (Statement statement = connection.createStatement();
          ResultSet rs = statement.executeQuery("select count(*) from seeded")) {
        rs.next();
        assertEquals(1, rs.getInt(1));
      }
    }
  }

  @Test
  @DisplayName("runs a migration holding a literal placeholder when its config turns them off")
  void honoursScriptConfig() throws Exception {
    Path directory = Files.createDirectory(tempDir.resolve("migrations"));
    Files.writeString(
        directory.resolve("V1__literal.sql"), "create table literal as select '${name}' as x;");
    Files.writeString(directory.resolve("V1__literal.sql.conf"), "placeholderReplacement=false\n");

    try (Connection connection = newDatabase("script_config")) {
      new FlywayMigrationExecutor()
          .executeMigrationScripts(DatabaseType.POSTGRESQL, "filesystem:" + directory, connection);

      try (Statement statement = connection.createStatement();
          ResultSet rs = statement.executeQuery("select x from literal")) {
        rs.next();
        assertEquals("${name}", rs.getString(1));
      }
    }
  }

  /** The tests share a server, and an installed database is not installed again. */
  private static Connection newDatabase(String name) throws SQLException {
    try (Connection connection =
        DriverManager.getConnection(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
      execute(connection, "create database " + name);
    }
    String url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/" + name);
    return DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword());
  }

  private static void execute(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }
}
