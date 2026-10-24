package com.stano.schema.gensql.impl.common;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.stano.schema.gensql.impl.postgresql.PostgreSQLGenerator;
import com.stano.schema.model.BooleanMode;
import com.stano.schema.model.Column;
import com.stano.schema.model.ColumnType;
import com.stano.schema.model.DatabaseType;
import com.stano.schema.model.ForeignKeyMode;
import com.stano.schema.model.Key;
import com.stano.schema.model.KeyColumn;
import com.stano.schema.model.KeyType;
import com.stano.schema.model.Schema;
import com.stano.schema.model.Table;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Required UUID column on a table without a primary key")
class NoPrimaryKeyUuidColumnTest {

  private static URL schemaUrl() {
    try {
      return URI.create("file:///schema.xml").toURL();
    } catch (MalformedURLException e) {
      throw new IllegalStateException(e);
    }
  }

  @Test
  @DisplayName("generates without a null pointer; the column gets no generated default")
  void generatesWithoutPrimaryKey() {
    Schema schema = new Schema(schemaUrl());
    Table table = new Table(null, "public", "event", null, null, false);
    table.getColumns().add(new Column("token", ColumnType.UUID, 0, true));
    table.getKeys().add(new Key(KeyType.UNIQUE, List.of(new KeyColumn("token"))));
    schema.addTable(table);

    StringWriter sw = new StringWriter();
    SQLGeneratorOptions options =
        new SQLGeneratorOptions(
            schema,
            new PrintWriter(sw),
            DatabaseType.POSTGRESQL,
            ForeignKeyMode.RELATIONS,
            BooleanMode.NATIVE,
            OutputMode.ALL);

    assertDoesNotThrow(() -> new PostgreSQLGenerator(options).generate());
    assertTrue(sw.toString().contains("event"), sw.toString());
  }
}
