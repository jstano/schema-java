package com.stano.schema.diff.change;

import com.stano.schema.diff.SchemaChange;

/** The new schema puts objects in a SQL schema the old one didn't use. */
public class AddSchemaChange implements SchemaChange {
  private final String schemaName;

  public AddSchemaChange(String schemaName) {
    this.schemaName = schemaName;
  }

  public String getSchemaName() {
    return schemaName;
  }
}
