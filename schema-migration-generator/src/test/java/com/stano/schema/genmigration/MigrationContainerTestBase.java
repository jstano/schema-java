package com.stano.schema.genmigration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.stano.schema.gensql.impl.common.OutputMode;
import com.stano.schema.gensql.impl.common.SQLGeneratorFactory;
import com.stano.schema.gensql.impl.common.SQLGeneratorOptions;
import com.stano.schema.model.BooleanMode;
import com.stano.schema.model.DatabaseType;
import com.stano.schema.model.Schema;
import com.stano.schema.parser.SchemaParser;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URL;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.testcontainers.containers.JdbcDatabaseContainer;

/** Applies generated migrations to a real database server. */
abstract class MigrationContainerTestBase {

  protected abstract JdbcDatabaseContainer<?> container();

  protected abstract DatabaseType databaseType();

  /** Splits a generated script into the pieces the JDBC driver can execute one at a time. */
  protected abstract List<String> batches(String script);

  /** Returns the JDBC URL of the named database on the container. */
  protected abstract String databaseUrl(String database);

  @Test
  @DisplayName("creates new tables from an empty schema and can be run twice")
  void createsTablesInEmptyDatabase() throws Exception {
    try (Connection connection = newDatabase("from_empty")) {
      Schema empty = new Schema(MigrationContainerTestBase.class.getResource("/"));
      String migration = migration(empty, load("v2"));

      run(connection, migration);
      run(connection, migration);

      insertAccountAndLogin(connection);
      assertEquals(1, count(connection, "Login"));
    }
  }

  @Test
  @DisplayName("upgrades an installed database that holds data and can be run twice")
  void upgradesInstalledDatabase() throws Exception {
    try (Connection connection = newDatabase("upgrade")) {
      run(connection, install(load("v1")));
      execute(connection, "insert into Account (Name) values ('existing')");
      String migration = migration(load("v1"), load("v2"));

      run(connection, migration);
      run(connection, migration);

      insertAccountAndLogin(connection);
      assertEquals(2, count(connection, "Account"));
      assertEquals(1, count(connection, "Login"));
    }
  }

  @Test
  @DisplayName("halts when a required column with no default is added to an existing table")
  void haltsOnRequiredColumnWithoutDefault() throws Exception {
    try (Connection connection = newDatabase("halt")) {
      run(connection, install(load("v1")));
      String migration = migration(load("v1"), load("required-column"));

      SQLException e = assertThrows(SQLException.class, () -> run(connection, migration));

      assertTrue(e.getMessage().contains("Migration halted"), e.getMessage());
    }
  }

  @ParameterizedTest
  @EnumSource(BooleanMode.class)
  @DisplayName("adds and changes boolean and uuid defaults the way a fresh install writes them")
  void appliesBooleanAndUuidDefaults(BooleanMode mode) throws Exception {
    Schema v1 = load("defaults-v1", mode);
    Schema v2 = load("defaults-v2", mode);
    try (Connection connection = newDatabase("defaults_" + mode.name().toLowerCase())) {
      run(connection, install(v1));
      execute(connection, "insert into Account (Name) values ('a')");
      execute(connection, "insert into Account (Name) values ('b')");
      String migration = migration(v1, v2);

      run(connection, migration);
      run(connection, migration);
      execute(connection, "insert into Account (Name) values ('c')");

      assertEquals(
          3, count(connection, "Account where Active = " + literal(mode, true)), migration);
      assertEquals(1, count(connection, "Account where Flag = " + literal(mode, false)), migration);
      assertEquals(3, count(connection, "(select distinct Token from Account) t"), migration);
      assertThrows(
          SQLException.class,
          () -> execute(connection, "update Account set Verified = 'maybe'"),
          migration);
    }
  }

  /** How a boolean value is written in SQL for the mode and database. */
  private String literal(BooleanMode mode, boolean value) {
    return switch (mode) {
      case YES_NO -> value ? "'Yes'" : "'No'";
      case YN -> value ? "'Y'" : "'N'";
      case NATIVE -> databaseType() == DatabaseType.SQL_SERVER ? (value ? "1" : "0") : "" + value;
    };
  }

  private static Schema load(String version, BooleanMode mode) throws Exception {
    Schema schema = load(version);
    schema.setBooleanMode(mode);
    return schema;
  }

  protected Connection newDatabase(String database) throws SQLException {
    try (Connection connection = connect(container().getJdbcUrl())) {
      execute(connection, "create database " + database);
    }
    return connect(databaseUrl(database));
  }

  private Connection connect(String url) throws SQLException {
    return DriverManager.getConnection(url, container().getUsername(), container().getPassword());
  }

  protected static Schema load(String version) throws Exception {
    URL url =
        MigrationContainerTestBase.class.getResource("/migration-container-" + version + ".xml");
    try (InputStream in = url.openStream()) {
      return new SchemaParser().parseSchema(url, in);
    }
  }

  private String install(Schema schema) {
    StringWriter sw = new StringWriter();
    new SQLGeneratorFactory()
        .createSQLGenerator(
            new SQLGeneratorOptions(
                schema,
                new PrintWriter(sw),
                databaseType(),
                schema.getForeignKeyMode(),
                schema.getBooleanMode(),
                OutputMode.ALL))
        .generate();
    return sw.toString();
  }

  protected String migration(Schema oldSchema, Schema newSchema) {
    StringWriter sw = new StringWriter();
    new GenMigration()
        .generateMigrationSQL(oldSchema, newSchema, databaseType(), new PrintWriter(sw, true));
    return sw.toString();
  }

  protected void run(Connection connection, String script) throws SQLException {
    for (String batch : batches(script)) {
      if (!batch.isBlank()) {
        execute(connection, batch);
      }
    }
  }

  protected static void execute(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }

  private static void insertAccountAndLogin(Connection connection) throws SQLException {
    execute(connection, "insert into Account (Name) values ('new')");
    execute(
        connection,
        "insert into Login (AccountID, Code, Method, Attempts)"
            + " select max(ID), 'a', 'P', 1 from Account");
  }

  protected static int count(Connection connection, String table) throws SQLException {
    try (Statement statement = connection.createStatement();
        ResultSet rows = statement.executeQuery("select count(*) from " + table)) {
      rows.next();
      return rows.getInt(1);
    }
  }
}
