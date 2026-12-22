package com.stano.schema.genmigration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.stano.schema.model.DatabaseType;
import com.stano.schema.model.ForeignKeyMode;
import com.stano.schema.model.Schema;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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

  @Test
  @DisplayName("names a uniqueidentifier key when the delete trigger refuses a delete")
  void reportsUniqueIdentifierKeyOnRefusedDelete() throws Exception {
    Schema schema =
        parse(
            "<table name=\"parent\"><columns><column name=\"id\" type=\"uuid\""
                + " required=\"true\"/></columns><keys><primary><column"
                + " name=\"id\"/></primary></keys></table><table name=\"child\"><columns><column"
                + " name=\"parent_id\" type=\"uuid\"/></columns><relations><relation"
                + " src=\"parent_id\" table=\"parent\" column=\"id\""
                + " type=\"enforce\"/></relations></table>");
    schema.setForeignKeyMode(ForeignKeyMode.TRIGGERS);
    String id = "11111111-2222-3333-4444-555555555555";
    try (Connection connection = newDatabase("uuid_delete")) {
      run(connection, install(schema));
      execute(connection, "insert into parent values ('" + id + "')");
      execute(connection, "insert into child values ('" + id + "')");

      SQLException e =
          assertThrows(SQLException.class, () -> execute(connection, "delete from parent"));

      assertTrue(e.getMessage().contains(id.toUpperCase()), e.getMessage());
      assertTrue(e.getMessage().contains("cannot be deleted"), e.getMessage());
    }
  }

  @Test
  @DisplayName("can run the install script for routines and schema-only views twice")
  void reinstallsRoutinesAndViewSchemas() throws Exception {
    Schema schema =
        parse(
            "<schema name=\"rpt\"><view name=\"one\">select 1 as x</view></schema>"
                + routine(
                    "function",
                    "scalar_fn",
                    "create function dbo.scalar_fn() returns int as begin return 1 end")
                + routine(
                    "function",
                    "table_fn",
                    "create function dbo.table_fn() returns table as return (select 1 as x)")
                + routine("procedure", "proc_one", "create procedure dbo.proc_one as select 1"));
    try (Connection connection = newDatabase("routines")) {
      run(connection, install(schema));
      run(connection, install(schema));

      assertEquals(1, count(connection, "rpt.one"));
      assertEquals(1, count(connection, "dbo.table_fn()"));
    }
  }

  @Test
  @DisplayName("adds keys and indexes with the same options as a fresh install")
  void addsKeysWithTheirOptions() throws Exception {
    String columns =
        "<columns><column name=\"id\" type=\"int\" required=\"true\"/>"
            + "<column name=\"a\" type=\"int\" required=\"true\"/>"
            + "<column name=\"b\" type=\"int\"/></columns>";
    Schema v1 = parse("<table name=\"t\">" + columns + "</table>");
    Schema v2 =
        parse(
            "<table name=\"t\">"
                + columns
                + "<keys><primary><column name=\"id\"/></primary>"
                + "<unique cluster=\"true\"><column name=\"a\"/></unique>"
                + "<index include=\"b\" compress=\"true\"><column name=\"a\"/></index>"
                + "</keys></table>");
    try (Connection connection = newDatabase("key_options")) {
      run(connection, install(v1));

      run(connection, migration(v1, v2));

      String indexes = "sys.indexes where object_id = object_id('t')";
      assertEquals(
          1, count(connection, indexes + " and name = 'pk_t' and type_desc = 'NONCLUSTERED'"));
      assertEquals(
          1, count(connection, indexes + " and name = 'ak_t1' and type_desc = 'CLUSTERED'"));
      assertEquals(
          1,
          count(
              connection,
              "sys.index_columns where object_id = object_id('t') and is_included_column = 1"));
      assertEquals(
          1,
          count(
              connection,
              "sys.partitions p join sys.indexes i on i.object_id = p.object_id and i.index_id ="
                  + " p.index_id where i.name = 'ix_t1' and p.data_compression_desc = 'PAGE'"));
    }
  }

  private static String routine(String kind, String name, String sql) {
    return "<"
        + kind
        + " name=\""
        + name
        + "\"><sql databaseType=\"sqlserver\">"
        + sql
        + "</sql></"
        + kind
        + ">";
  }
}
