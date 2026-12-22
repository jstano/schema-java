package com.stano.schema.model;

/**
 * How a table, view or routine is referred to across schemas: its bare name in the default {@code
 * public} schema, and {@code schema.name} in any other.
 */
public final class QualifiedName {
  private static final String DEFAULT_SCHEMA = "public";

  private QualifiedName() {}

  public static String of(String schemaName, String name) {
    return isDefault(schemaName) ? name : schemaName + "." + name;
  }

  /** The schema part of a reference, or {@code null} for a bare name. */
  public static String schemaOf(String reference) {
    int dot = reference.indexOf('.');
    return dot < 0 ? null : reference.substring(0, dot);
  }

  /** The reference without its schema part. */
  public static String nameOf(String reference) {
    return reference.substring(reference.indexOf('.') + 1);
  }

  private static boolean isDefault(String schemaName) {
    return schemaName == null
        || schemaName.isBlank()
        || schemaName.equalsIgnoreCase(DEFAULT_SCHEMA);
  }
}
