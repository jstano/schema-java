package com.stano.schema.genmigration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.stano.schema.gensql.impl.common.OutputMode;
import com.stano.schema.gensql.impl.common.SQLGeneratorFactory;
import com.stano.schema.gensql.impl.common.SQLGeneratorOptions;
import com.stano.schema.model.BooleanMode;
import com.stano.schema.model.DatabaseType;
import com.stano.schema.model.ForeignKeyMode;
import com.stano.schema.model.Schema;
import com.stano.schema.parser.SchemaParser;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URL;
import java.nio.charset.StandardCharsets;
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

  protected String install(Schema schema) {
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

  private static final String ID = "<column name=\"id\" type=\"int\" required=\"true\"/>";
  private static final String PRIMARY_KEY = "<keys><primary><column name=\"id\"/></primary></keys>";

  @Test
  @DisplayName("drops related tables whichever order they are declared in, and can be run twice")
  void dropsRelatedTables() throws Exception {
    String keep = "<table name=\"keep\"><columns>" + ID + "</columns></table>";
    Schema v1 =
        parse(
            keep
                + relatedTable("account", "invoice_id", "invoice")
                + relatedTable("invoice", "account_id", "account"));
    Schema v2 = parse(keep);
    try (Connection connection = newDatabase("drop_related")) {
      run(connection, install(v1));
      String migration = migration(v1, v2);

      run(connection, migration);
      run(connection, migration);

      assertThrows(SQLException.class, () -> count(connection, "account"), migration);
      assertThrows(SQLException.class, () -> count(connection, "invoice"), migration);
    }
  }

  @Test
  @DisplayName("changes a view that other views read, and can be run twice")
  void changesViewReadByOtherViews() throws Exception {
    String table = "<table name=\"t\"><columns>" + ID + "</columns></table>";
    // Declared dependents-first, so declaration order is the wrong order for creating them.
    String dependents =
        "<view name=\"top_view\">select id from middle_view</view>"
            + "<view name=\"middle_view\">select id from base_view</view>";
    Schema v1 = parse(table + "<view name=\"base_view\">select id from t</view>");
    Schema v2 = parse(table + dependents + "<view name=\"base_view\">select id from t</view>");
    Schema v3 =
        parse(
            table
                + dependents
                + "<view name=\"base_view\">select id from t where id > 1</view>"
                    .replace("id > 1", "id &gt; 1"));
    try (Connection connection = newDatabase("view_chain")) {
      run(connection, install(v1));
      execute(connection, "insert into t (id) values (1)");
      execute(connection, "insert into t (id) values (2)");
      run(connection, migration(v1, v2));
      String migration = migration(v2, v3);

      run(connection, migration);
      run(connection, migration);

      assertEquals(1, count(connection, "top_view"), migration);
    }
  }

  @Test
  @DisplayName("installs and migrates tables that share a name across schemas")
  void migratesSameNamedTablesInTwoSchemas() throws Exception {
    Schema v1 = twoSchemas("", "", "", "");
    Schema v2 =
        twoSchemas(
            "<column name=\"note\" type=\"varchar\" length=\"20\"/>"
                + "<column name=\"qty\" type=\"int\" required=\"true\" default=\"1\"/>",
            "<index><column name=\"note\"/></index>",
            "<view name=\"open_orders\">select id from sales.orders</view>",
            "<schema name=\"audit\"><table name=\"orders\"><columns>"
                + ID
                + "</columns>"
                + PRIMARY_KEY
                + "</table></schema>");
    try (Connection connection = newDatabase("two_schemas")) {
      run(connection, install(v1));
      String upgrade = migration(v1, v2);

      run(connection, upgrade);
      run(connection, upgrade);

      execute(connection, "insert into orders (id) values (1)");
      execute(connection, "insert into sales.orders (id) values (2)");
      execute(connection, "insert into sales.line (id, order_id) values (1, 2)");
      assertEquals(1, count(connection, "sales.open_orders"), upgrade);
      assertEquals(0, count(connection, "audit.orders"), upgrade);
      // The bare name in sales.line means sales.orders, which has no order 1.
      assertThrows(
          SQLException.class,
          () -> execute(connection, "insert into sales.line (id, order_id) values (2, 1)"),
          upgrade);

      // Undoing it drops the index, columns and view from the schema they are in.
      String downgrade = migration(v2, v1);
      run(connection, downgrade);
      run(connection, downgrade);
      assertThrows(
          SQLException.class,
          () -> execute(connection, "select note from sales.orders"),
          downgrade);
    }
  }

  @Test
  @DisplayName("enforces foreign keys by trigger between same-named tables in two schemas")
  void installsTriggersForSameNamedTables() throws Exception {
    Schema schema = twoSchemas("", "", "", "");
    schema.setForeignKeyMode(ForeignKeyMode.TRIGGERS);
    try (Connection connection = newDatabase("two_schemas_triggers")) {
      run(connection, install(schema));
      run(connection, install(schema));
      execute(connection, "insert into sales.orders (id) values (1)");
      execute(connection, "insert into sales.line (id, order_id) values (1, 1)");

      assertThrows(
          SQLException.class, () -> execute(connection, "delete from sales.orders where id = 1"));
    }
  }

  @Test
  @DisplayName("keeps trigger-enforced foreign keys up to date through migrations")
  void migratesTriggerEnforcedForeignKeys() throws Exception {
    String invoice = relatedTable("invoice", "account_id", "account");
    String line = relatedTable("line", "invoice_id", "invoice").replace("enforce", "cascade");
    Schema v1 = triggerSchema(plainTable("account"));
    Schema v2 = triggerSchema(plainTable("account") + invoice + line);
    Schema v3 = triggerSchema(plainTable("account") + invoice);
    try (Connection connection = newDatabase("trigger_mode")) {
      run(connection, install(v1));
      String upgrade = migration(v1, v2);

      run(connection, upgrade);
      run(connection, upgrade);

      assertEquals(0, foreignKeyCount(connection), upgrade);
      execute(connection, "insert into account (id) values (1)");
      execute(connection, "insert into invoice (id, account_id) values (1, 1)");
      execute(connection, "insert into line (id, invoice_id) values (1, 1)");
      assertThrows(
          SQLException.class,
          () -> execute(connection, "insert into invoice (id, account_id) values (2, 9)"),
          upgrade);
      assertThrows(
          SQLException.class,
          () -> execute(connection, "delete from account where id = 1"),
          upgrade);

      String downgrade = migration(v2, v3);
      run(connection, downgrade);
      run(connection, downgrade);

      // The cascade into the dropped table is gone from the invoice delete trigger.
      execute(connection, "delete from invoice where id = 1");
      execute(connection, "delete from account where id = 1");
      assertEquals(0, count(connection, "account"), downgrade);
    }
  }

  private static Schema triggerSchema(String body) throws Exception {
    Schema schema = parse(body);
    schema.setForeignKeyMode(ForeignKeyMode.TRIGGERS);
    return schema;
  }

  private static String plainTable(String name) {
    return "<table name=\"" + name + "\"><columns>" + ID + "</columns>" + PRIMARY_KEY + "</table>";
  }

  protected static int foreignKeyCount(Connection connection) throws SQLException {
    return count(
        connection, "information_schema.table_constraints where constraint_type = 'FOREIGN KEY'");
  }

  private static Schema twoSchemas(String columns, String indexes, String view, String extraSchema)
      throws Exception {
    String orders =
        "<table name=\"orders\"><columns>"
            + ID
            + "%s</columns>"
            + "<keys><primary><column name=\"id\"/></primary>%s</keys></table>";
    return parse(
        orders.formatted("", "")
            + "<schema name=\"sales\">"
            + orders.formatted(columns, indexes)
            + relatedTable("line", "order_id", "orders")
            + view
            + "</schema>"
            + extraSchema);
  }

  private static String relatedTable(String name, String column, String parent) {
    return "<table name=\""
        + name
        + "\"><columns>"
        + ID
        + "<column name=\""
        + column
        + "\" type=\"int\"/></columns>"
        + PRIMARY_KEY
        + "<relations><relation src=\""
        + column
        + "\" table=\""
        + parent
        + "\" column=\"id\" type=\"enforce\"/></relations></table>";
  }

  protected static Schema parse(String body) throws Exception {
    String xml = "<database xmlns=\"http://stano.com/database\">" + body + "</database>";
    return new SchemaParser()
        .parseSchema(
            MigrationContainerTestBase.class.getResource("/"),
            new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
  }
}
