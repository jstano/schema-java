package com.stano.schema.gensql.impl.common;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.stano.schema.gensql.impl.h2.H2Generator;
import com.stano.schema.gensql.impl.postgresql.PostgreSQLGenerator;
import com.stano.schema.gensql.impl.sqlserver.SQLServerGenerator;
import com.stano.schema.model.BooleanMode;
import com.stano.schema.model.DatabaseType;
import com.stano.schema.model.ForeignKeyMode;
import com.stano.schema.model.Schema;
import com.stano.schema.parser.SchemaParser;
import java.io.ByteArrayInputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("Database-specific column <check> elements")
class DatabaseSpecificCheckTest {

  private static final String XML =
      """
      <?xml version="1.0" encoding="UTF-8"?>
      <database xmlns="http://stano.com/database">
        <table name="Widget">
          <columns>
            <column name="Qty" type="int">
              <check>Qty &gt; 0</check>
              <check databaseType="postgresql">Qty &gt; 100</check>
            </column>
            <column name="Size" type="int">
              <check databaseType="sqlserver">Size &gt; 7</check>
            </column>
          </columns>
        </table>
      </database>
      """;

  private static String generate(DatabaseType databaseType) throws Exception {
    return generate(XML, databaseType);
  }

  private static String generate(String xml, DatabaseType databaseType) throws Exception {
    Schema schema =
        new SchemaParser()
            .parseSchema(
                URI.create("file:///schema.xml").toURL(),
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));

    StringWriter sw = new StringWriter();
    SQLGeneratorOptions options =
        new SQLGeneratorOptions(
            schema,
            new PrintWriter(sw),
            databaseType,
            ForeignKeyMode.RELATIONS,
            BooleanMode.NATIVE,
            OutputMode.ALL);

    switch (databaseType) {
      case POSTGRESQL -> new PostgreSQLGenerator(options).generate();
      case SQL_SERVER -> new SQLServerGenerator(options).generate();
      case H2 -> new H2Generator(options).generate();
    }

    return sw.toString();
  }

  @Test
  @DisplayName("PostgreSQL uses its own check, and ignores the SQL Server one")
  void postgresqlUsesItsOwnCheck() throws Exception {
    String sql = generate(DatabaseType.POSTGRESQL);

    assertTrue(sql.contains("Qty > 100"), sql);
    assertFalse(sql.contains("Qty > 0"), sql);
    assertFalse(sql.contains("Size > 7"), sql);
  }

  @Test
  @DisplayName("SQL Server falls back to the generic check, and applies its own")
  void sqlServerFallsBackToGenericCheck() throws Exception {
    String sql = generate(DatabaseType.SQL_SERVER);

    assertTrue(sql.contains("Qty > 0"), sql);
    assertTrue(sql.contains("Size > 7"), sql);
    assertFalse(sql.contains("Qty > 100"), sql);
  }

  private static final String SQLITE_XML =
      """
      <?xml version="1.0" encoding="UTF-8"?>
      <database xmlns="http://stano.com/database">
        <table name="Widget">
          <columns>
            <column name="Qty" type="int">
              <check databaseType="sqlite">Qty &gt; 999</check>
            </column>
          </columns>
          <constraints>
            <constraint name="ck_sqlite" databaseType="sqlite">check (sqlite_constraint)</constraint>
          </constraints>
          <initialData>
            <sql databaseType="sqlite">insert into Widget values (sqlite_data)</sql>
          </initialData>
          <triggers>
            <update databaseType="sqlite">select sqlite_trigger</update>
          </triggers>
        </table>
        <view name="v_sqlite" databaseType="sqlite">select sqlite_view</view>
        <function name="f">
          <sql databaseType="sqlite">select sqlite_function</sql>
        </function>
        <procedure name="p">
          <sql databaseType="sqlite">select sqlite_procedure</sql>
        </procedure>
        <otherSql databaseType="sqlite" order="top">select sqlite_other</otherSql>
      </database>
      """;

  @ParameterizedTest
  @EnumSource(DatabaseType.class)
  @DisplayName("SQL tagged for sqlite, which only the Rust tooling supports, is ignored")
  void sqliteContentIsIgnored(DatabaseType databaseType) throws Exception {
    String sql = generate(SQLITE_XML, databaseType);

    assertFalse(sql.contains("sqlite_"), sql);
    assertFalse(sql.contains("Qty > 999"), sql);
    assertFalse(sql.contains("v_sqlite"), sql);
  }
}
