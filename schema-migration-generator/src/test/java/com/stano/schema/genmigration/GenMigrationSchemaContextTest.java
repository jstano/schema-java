package com.stano.schema.genmigration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.stano.schema.diff.ChangeSet;
import com.stano.schema.diff.change.AddColumnChange;
import com.stano.schema.model.Column;
import com.stano.schema.model.DatabaseType;
import com.stano.schema.model.Schema;
import com.stano.schema.parser.SchemaParser;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URL;
import java.util.function.Consumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("GenMigration schema context")
class GenMigrationSchemaContextTest {

  private static final String RESOURCE = "/migration-enum-min-schema.xml";

  private static Schema loadSchema() throws Exception {
    URL url = GenMigrationSchemaContextTest.class.getResource(RESOURCE);
    try (InputStream in = url.openStream()) {
      return new SchemaParser().parseSchema(url, in);
    }
  }

  private static ChangeSet addColumns(Schema schema) {
    ChangeSet changeSet = new ChangeSet();
    for (Column column : schema.getTable("Person").getColumns()) {
      if (column.getName().equals("Gender") || column.getName().equals("Age")) {
        changeSet.addChange(new AddColumnChange("Person", column));
      }
    }
    return changeSet;
  }

  /** What the Gender enum column renders as per dialect once the schema is known. */
  private static String expectedEnumType(DatabaseType type) {
    return switch (type) {
      case POSTGRESQL -> "Gender gender_type";
      case H2 -> "Gender enum('M','F')";
      default -> "Gender nchar(1)";
    };
  }

  private static String generate(Consumer<PrintWriter> action) {
    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    action.accept(pw);
    pw.flush();
    return sw.toString();
  }

  @ParameterizedTest
  @EnumSource(
      value = DatabaseType.class,
      names = {"POSTGRESQL", "H2", "SQL_SERVER"})
  @DisplayName("passes the new schema so enum columns are sized and minValue checks are kept")
  void schemaOverloadKeepsEnumSizingAndChecks(DatabaseType type) throws Exception {
    Schema schema = loadSchema();
    String sql =
        generate(
            pw -> new GenMigration().generateMigrationSQL(type, addColumns(schema), schema, pw));

    assertFalse(sql.contains("varchar(255)"), sql);
    assertTrue(sql.contains(expectedEnumType(type)), sql);
    assertTrue(sql.contains(">= 1"), sql);
  }

  @ParameterizedTest
  @EnumSource(
      value = DatabaseType.class,
      names = {"POSTGRESQL", "H2", "SQL_SERVER"})
  @DisplayName("diffing two schemas passes the new schema to the generator")
  void oldNewOverloadKeepsEnumSizingAndChecks(DatabaseType type) throws Exception {
    Schema oldSchema = loadSchema();
    Schema newSchema = loadSchema();
    oldSchema.getTable("Person").getColumns().removeIf(c -> !c.getName().equals("ID"));

    String sql =
        generate(pw -> new GenMigration().generateMigrationSQL(oldSchema, newSchema, type, pw));

    assertFalse(sql.contains("varchar(255)"), sql);
    assertTrue(sql.contains(expectedEnumType(type)), sql);
    assertTrue(sql.contains(">= 1"), sql);
  }

  @ParameterizedTest
  @EnumSource(
      value = DatabaseType.class,
      names = {"POSTGRESQL", "H2", "SQL_SERVER"})
  @DisplayName("the schema-less overload still falls back to varchar(255) for enums")
  void schemalessOverloadStillDegrades(DatabaseType type) throws Exception {
    Schema schema = loadSchema();
    String sql =
        generate(pw -> new GenMigration().generateMigrationSQL(type, addColumns(schema), pw));

    assertTrue(sql.contains("varchar(255)"), sql);
  }
}
