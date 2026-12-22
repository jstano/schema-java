package com.stano.schema.gendiagram.impl;

import com.stano.schema.model.Schema;
import com.stano.schema.model.Table;

/** Turns schema names into identifiers the Mermaid and PlantUML grammars accept. */
final class DiagramIdentifiers {
  private DiagramIdentifiers() {}

  /** The identifier for a table, carrying its schema only when another table has its name. */
  static String ofTable(Schema schema, String reference) {
    Table table = schema.getOptionalTable(reference).orElse(null);
    if (table == null) {
      return of(reference);
    }
    boolean shared =
        schema.getTables().stream()
            .anyMatch(other -> other != table && other.getName().equalsIgnoreCase(table.getName()));
    return of(shared ? table.getQualifiedName() : table.getName());
  }

  /** Replaces every character outside {@code [A-Za-z0-9_]} with an underscore. */
  static String of(String name) {
    StringBuilder id = new StringBuilder(name.length());
    name.codePoints()
        .forEach(
            cp ->
                id.append(
                    cp < 128 && (Character.isLetterOrDigit(cp) || cp == '_') ? (char) cp : '_'));
    return id.toString();
  }
}
