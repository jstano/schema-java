package com.stano.schema.diff.change;

import com.stano.schema.diff.SchemaChange;
import com.stano.schema.model.Key;

/** A key or index that is unchanged except for whether it is compressed. */
public final class ChangeKeyCompressionChange implements SchemaChange {
  private final String tableName;
  private final Key key;
  private final int ordinal;

  /**
   * @param tableName the table the key is on
   * @param key the key as it should now be
   * @param ordinal the position the existing object's name is numbered with
   */
  public ChangeKeyCompressionChange(String tableName, Key key, int ordinal) {
    this.tableName = tableName;
    this.key = key;
    this.ordinal = ordinal;
  }

  public String getTableName() {
    return tableName;
  }

  public Key getKey() {
    return key;
  }

  public int getOrdinal() {
    return ordinal;
  }
}
