package com.stano.schema.genmigration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.stano.schema.model.DatabaseType;
import com.stano.schema.model.Schema;
import com.stano.schema.parser.SchemaParser;
import java.io.ByteArrayInputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Applies generated migrations to an in-memory H2 database. */
@DisplayName("Migrations on H2")
class H2MigrationExecutionTest {

  @Test
  @DisplayName("adds, then drops, views and routines with migrations that can be run twice")
  void addsAndDropsViewsAndRoutines() throws Exception {
    Schema v1 = parse("");
    Schema v2 =
        parse(
            "<schema name=\"rpt\"><view name=\"one\">select 1 as x</view></schema>"
                + routine("function", "abs_it", "java.lang.Math.abs(int)")
                + routine("procedure", "negate_it", "java.lang.Math.negateExact(int)"));
    try (Connection connection = DriverManager.getConnection("jdbc:h2:mem:routines")) {
      String upgrade = migration(v1, v2);

      run(connection, upgrade);
      run(connection, upgrade);

      assertEquals(1, value(connection, "select x from rpt.one"));
      assertEquals(2, value(connection, "call abs_it(-2)"));
      assertEquals(-2, value(connection, "call negate_it(2)"));

      String downgrade = migration(v2, v1);
      run(connection, downgrade);
      run(connection, downgrade);

      assertThrows(SQLException.class, () -> value(connection, "call abs_it(-2)"), downgrade);
    }
  }

  private static String routine(String element, String name, String method) {
    return "<"
        + element
        + " name=\""
        + name
        + "\"><sql databaseType=\"h2\">create alias "
        + name
        + " for '"
        + method
        + "'</sql></"
        + element
        + ">";
  }

  private static Schema parse(String body) throws Exception {
    String xml = "<database xmlns=\"http://stano.com/database\">" + body + "</database>";
    return new SchemaParser()
        .parseSchema(
            URI.create("file:/schema.xml").toURL(),
            new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
  }

  private static String migration(Schema oldSchema, Schema newSchema) {
    StringWriter sw = new StringWriter();
    new GenMigration()
        .generateMigrationSQL(oldSchema, newSchema, DatabaseType.H2, new PrintWriter(sw, true));
    return sw.toString();
  }

  private static void run(Connection connection, String script) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.execute(script);
    }
  }

  private static int value(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement();
        ResultSet rows = statement.executeQuery(sql)) {
      rows.next();
      return rows.getInt(1);
    }
  }
}
