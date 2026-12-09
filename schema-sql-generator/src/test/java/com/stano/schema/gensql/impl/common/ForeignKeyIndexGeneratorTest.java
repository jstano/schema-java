package com.stano.schema.gensql.impl.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.stano.schema.gensql.GenSQL;
import com.stano.schema.model.BooleanMode;
import com.stano.schema.model.Column;
import com.stano.schema.model.ColumnType;
import com.stano.schema.model.DatabaseType;
import com.stano.schema.model.ForeignKeyMode;
import com.stano.schema.model.Key;
import com.stano.schema.model.KeyColumn;
import com.stano.schema.model.KeyType;
import com.stano.schema.model.Relation;
import com.stano.schema.model.RelationType;
import com.stano.schema.model.Schema;
import com.stano.schema.model.Table;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.MalformedURLException;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("IndexGenerator foreign key indexes")
class ForeignKeyIndexGeneratorTest {

  private static Schema schema(Key... childIndexes) {
    Schema schema;
    try {
      schema = new Schema(URI.create("file:///test-schema.xml").toURL());
    } catch (MalformedURLException e) {
      throw new IllegalStateException(e);
    }

    Table parent = new Table(schema, "public", "parent", null, null, false);
    parent.getColumns().add(new Column("id", ColumnType.INT, 0, true));
    parent.getKeys().add(new Key(KeyType.PRIMARY, List.of(new KeyColumn("id"))));
    schema.addTable(parent);

    Table child = new Table(schema, "public", "child", null, null, false);
    child.getColumns().add(new Column("id", ColumnType.INT, 0, true));
    child.getColumns().add(new Column("parent_id", ColumnType.INT, 0, true));
    child.getKeys().add(new Key(KeyType.PRIMARY, List.of(new KeyColumn("id"))));
    child
        .getRelations()
        .add(new Relation("child", "parent_id", "parent", "id", RelationType.CASCADE, false));
    child.getIndexes().addAll(List.of(childIndexes));
    schema.addTable(child);

    return schema;
  }

  private static String generate(
      DatabaseType databaseType, Schema schema, ForeignKeyMode mode, boolean indexForeignKeys) {
    StringWriter out = new StringWriter();
    new GenSQL()
        .generateSQL(
            databaseType,
            schema,
            new PrintWriter(out),
            mode,
            BooleanMode.NATIVE,
            OutputMode.INDEXES_ONLY,
            databaseType.getStatementSeparator(),
            0,
            false,
            null,
            0,
            indexForeignKeys);
    return out.toString();
  }

  @ParameterizedTest
  @EnumSource(
      value = DatabaseType.class,
      names = {"POSTGRESQL", "SQL_SERVER", "H2"})
  @DisplayName("emits an index on the referencing column for every database")
  void emitsAnIndexForEveryDatabase(DatabaseType databaseType) {
    String output = generate(databaseType, schema(), ForeignKeyMode.RELATIONS, true);

    assertTrue(output.contains("index ix_child1 on"), output);
    assertTrue(output.contains("(parent_id)"), output);
  }

  @Test
  @DisplayName("emits nothing unless enabled")
  void emitsNothingUnlessEnabled() {
    String output = generate(DatabaseType.POSTGRESQL, schema(), ForeignKeyMode.RELATIONS, false);

    assertFalse(output.contains("create index"), output);
  }

  @Test
  @DisplayName("emits nothing when foreign keys are not generated")
  void emitsNothingWhenForeignKeyModeIsNone() {
    String output = generate(DatabaseType.POSTGRESQL, schema(), ForeignKeyMode.NONE, true);

    assertFalse(output.contains("create index"), output);
  }

  @Test
  @DisplayName("skips foreign keys already covered by an explicit index prefix")
  void skipsCoveredForeignKeys() {
    Key explicit = new Key(KeyType.INDEX, List.of(new KeyColumn("PARENT_ID"), new KeyColumn("id")));

    String output =
        generate(DatabaseType.POSTGRESQL, schema(explicit), ForeignKeyMode.RELATIONS, true);

    assertEquals(1, output.split("create index", -1).length - 1, output);
  }

  @Test
  @DisplayName("names continue the ix_<table>N numbering after explicit indexes")
  void numberingContinuesAfterExplicitIndexes() {
    Key explicit = new Key(KeyType.INDEX, List.of(new KeyColumn("id"), new KeyColumn("parent_id")));
    Key other = new Key(KeyType.INDEX, List.of(new KeyColumn("id")));

    String output =
        generate(DatabaseType.POSTGRESQL, schema(other, explicit), ForeignKeyMode.RELATIONS, true);

    assertTrue(output.contains("create index ix_child3 on public.child (parent_id);"), output);
  }
}
