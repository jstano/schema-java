package com.stano.schema.diff.change;

import com.stano.schema.diff.SchemaChange;
import com.stano.schema.model.Table;

/**
 * Represents a table that exists in the new schema but not in the old one, and so must be created.
 * Carries the whole table: its columns, primary and unique keys, and check constraints are created
 * with it and are not reported separately. Indexes, relations, triggers and initial data are
 * reported as their own {@code Add*Change} instances.
 */
public final class AddTableChange implements SchemaChange {
  private final Table table;

  /**
   * Creates a change describing a table to add.
   *
   * @param table the new table, as defined in the new schema
   */
  public AddTableChange(Table table) {
    this.table = table;
  }

  /** Returns the new table. */
  public Table getTable() {
    return table;
  }

  /** Returns the name of the new table. */
  public String getTableName() {
    return table.getQualifiedName();
  }
}
