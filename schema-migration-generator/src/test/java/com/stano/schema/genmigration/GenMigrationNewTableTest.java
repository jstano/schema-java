package com.stano.schema.genmigration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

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
import java.sql.Statement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("GenMigration for new tables")
class GenMigrationNewTableTest {

  private static Schema loadSchema() throws Exception {
    URL url = GenMigrationNewTableTest.class.getResource("/migration-new-tables-schema.xml");
    try (InputStream in = url.openStream()) {
      return new SchemaParser().parseSchema(url, in);
    }
  }

  private static String migrationFromNothing(DatabaseType type) throws Exception {
    Schema oldSchema = new Schema(GenMigrationNewTableTest.class.getResource("/"));
    StringWriter sw = new StringWriter();
    new GenMigration()
        .generateMigrationSQL(oldSchema, loadSchema(), type, new PrintWriter(sw, true));
    return sw.toString();
  }

  @ParameterizedTest
  @EnumSource(
      value = DatabaseType.class,
      names = {"POSTGRESQL", "H2", "SQL_SERVER"})
  @DisplayName("creates each new table in one statement, with no halt for required columns")
  void createsNewTablesWithoutBackfillGuard(DatabaseType type) throws Exception {
    String sql = migrationFromNothing(type);

    assertEquals(2, sql.split("CREATE TABLE ", -1).length - 1, sql);
    assertFalse(sql.contains("Migration halted"), sql);
    assertFalse(sql.contains("ADD COLUMN"), sql);
    assertFalse(sql.contains("SET NOT NULL"), sql);
  }

  @Test
  @DisplayName("produces SQL for new tables that runs on H2")
  void migrationRunsOnH2() throws Exception {
    try (Connection connection = DriverManager.getConnection("jdbc:h2:mem:new-tables");
        Statement statement = connection.createStatement()) {
      for (String sql : migrationFromNothing(DatabaseType.H2).split(";\\s*\n")) {
        if (!sql.isBlank()) {
          statement.execute(sql);
        }
      }

      statement.execute("insert into Account (Name, Gender, Age) values ('a', 'M', 30)");
      statement.execute("insert into Login (AccountID) values (1)");
      try (ResultSet rows = statement.executeQuery("select count(*) from Login")) {
        rows.next();
        assertEquals(1, rows.getInt(1));
      }
    }
  }
}
