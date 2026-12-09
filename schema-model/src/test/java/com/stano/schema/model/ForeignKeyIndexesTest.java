package com.stano.schema.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Table foreign key indexes")
class ForeignKeyIndexesTest {

  private static Table child() {
    return new Table(null, "public", "child", null, null, false);
  }

  private static Relation relation(String fromColumn) {
    return new Relation("child", fromColumn, "parent", "id", RelationType.CASCADE, false);
  }

  private static Key index(String... columns) {
    return new Key(KeyType.INDEX, java.util.Arrays.stream(columns).map(KeyColumn::new).toList());
  }

  @Test
  @DisplayName("indexes the referencing column of a relation")
  void indexesTheReferencingColumn() {
    Table table = child();
    table.getRelations().add(relation("parent_id"));

    List<Key> result = table.getForeignKeyIndexes();

    assertEquals(1, result.size());
    assertEquals(KeyType.INDEX, result.get(0).getType());
    assertEquals("parent_id", result.get(0).getColumnsAsString());
  }

  @Test
  @DisplayName("skips columns covered as the leading columns of an index, case-insensitively")
  void skipsColumnsCoveredByAnIndexPrefix() {
    Table table = child();
    table.getRelations().add(relation("parent_id"));
    table.getIndexes().add(index("PARENT_ID", "name"));

    assertTrue(table.getForeignKeyIndexes().isEmpty());
  }

  @Test
  @DisplayName("skips columns covered by the primary key")
  void skipsColumnsCoveredByThePrimaryKey() {
    Table table = child();
    table.getRelations().add(relation("parent_id"));
    table.getKeys().add(new Key(KeyType.PRIMARY, List.of(new KeyColumn("parent_id"))));

    assertTrue(table.getForeignKeyIndexes().isEmpty());
  }

  @Test
  @DisplayName("a filtered index or a non-leading column does not count as covering")
  void filteredAndTrailingColumnsDoNotCover() {
    Table table = child();
    table.getRelations().add(relation("parent_id"));
    table
        .getIndexes()
        .add(
            new Key(
                KeyType.INDEX,
                List.of(new KeyColumn("parent_id")),
                false,
                false,
                false,
                null,
                "parent_id is not null"));
    table.getIndexes().add(index("name", "parent_id"));

    assertEquals(1, table.getForeignKeyIndexes().size());
  }

  @Test
  @DisplayName("relations sharing the same columns produce one index")
  void sharedColumnsProduceOneIndex() {
    Table table = child();
    table.getRelations().add(relation("parent_id"));
    table.getRelations().add(relation("parent_id"));

    assertEquals(1, table.getForeignKeyIndexes().size());
  }

  @Test
  @DisplayName("composite relations are indexed on all columns; DONOTHING relations are skipped")
  void compositeIndexedAndDoNothingSkipped() {
    Table table = child();
    table
        .getRelations()
        .add(
            Relation.composite(
                "child",
                "parent",
                List.of(new ColumnPair("a", "x"), new ColumnPair("b", "y")),
                RelationType.CASCADE,
                false));
    table
        .getRelations()
        .add(new Relation("child", "other_id", "parent", "id", RelationType.DONOTHING, false));

    List<Key> result = table.getForeignKeyIndexes();

    assertEquals(1, result.size());
    assertEquals("a,b", result.get(0).getColumnsAsString());
  }

  @Test
  @DisplayName("Schema.addForeignKeyIndexes adds each index once and is idempotent")
  void addForeignKeyIndexesIsIdempotent() {
    Schema schema = new Schema(null);
    Table table = child();
    table.getRelations().add(relation("parent_id"));
    schema.addTable(table);
    Table parent = new Table(null, "public", "parent", null, null, false);
    schema.addTable(parent);

    schema.addForeignKeyIndexes();
    schema.addForeignKeyIndexes();

    assertEquals(1, table.getIndexes().size());
    assertEquals("parent_id", table.getIndexes().get(0).getColumnsAsString());
    assertTrue(parent.getIndexes().isEmpty());
  }
}
