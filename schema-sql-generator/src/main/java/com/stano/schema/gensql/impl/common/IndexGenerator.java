package com.stano.schema.gensql.impl.common;

import com.stano.schema.model.ForeignKeyMode;
import com.stano.schema.model.Key;
import com.stano.schema.model.KeyType;
import com.stano.schema.model.Table;
import java.util.List;
import org.apache.commons.text.StringEscapeUtils;

public class IndexGenerator extends BaseGenerator {
  private static final String IX_PREFIX = "ix_";

  protected IndexGenerator(SQLGenerator sqlGenerator) {
    super(sqlGenerator);
  }

  public void outputIndexes() {
    schema.getTables().forEach(this::outputIndexes);
  }

  public void outputIndexes(Table table) {
    List<Key> foreignKeyIndexes = getForeignKeyIndexes(table);

    if (table.getIndexes().isEmpty() && foreignKeyIndexes.isEmpty()) {
      return;
    }

    for (int keyIndex = 0; keyIndex < table.getIndexes().size(); keyIndex++) {
      outputNumberedIndex(table, keyIndex, table.getIndexes().get(keyIndex));
    }

    // Foreign key indexes continue the numbering after the explicit ones.
    for (int i = 0; i < foreignKeyIndexes.size(); i++) {
      outputNumberedIndex(table, table.getIndexes().size() + i, foreignKeyIndexes.get(i));
    }

    sqlWriter.println();
  }

  private void outputNumberedIndex(Table table, int keyIndex, Key key) {
    if (key.getType() != KeyType.INDEX) {
      return;
    }

    String keyName = buildKeyName(IX_PREFIX, table.getName(), String.valueOf(keyIndex + 1));

    outputIndex(table, keyName.toLowerCase(), key);
  }

  /**
   * The indexes {@code indexForeignKeys} adds for {@code table}; empty when the option is off or
   * foreign keys aren't being generated at all.
   */
  private List<Key> getForeignKeyIndexes(Table table) {
    if (!sqlGenerator.getSqlGeneratorOptions().isIndexForeignKeys()
        || foreignKeyMode == ForeignKeyMode.NONE) {
      return List.of();
    }

    return table.getForeignKeyIndexes();
  }

  private void outputIndex(Table table, String keyName, Key key) {
    if (key.getType() == KeyType.INDEX) {
      String indexOptions = getIndexOptions(key);
      String indexColumns =
          String.join(
              ",",
              key.getColumns().stream()
                  .map(it -> StringEscapeUtils.unescapeXml(it.getName()))
                  .toArray(String[]::new));

      if (indexOptions == null) {
        sqlWriter.println(
            String.format(
                "create %sindex %s on %s (%s)%s",
                key.isUnique() ? "unique " : "",
                keyName.toLowerCase(),
                getFullyQualifiedTableName(table),
                indexColumns,
                statementSeparator));
      } else {
        sqlWriter.println(
            String.format(
                "create %sindex %s on %s (%s) %s%s",
                key.isUnique() ? "unique " : "",
                keyName.toLowerCase(),
                getFullyQualifiedTableName(table),
                indexColumns,
                indexOptions,
                statementSeparator));
      }
    }
  }

  protected String getIndexOptions(Key key) {
    return null;
  }
}
