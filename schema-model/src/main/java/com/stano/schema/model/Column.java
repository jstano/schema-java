package com.stano.schema.model;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * A single column definition within a {@link Table}, corresponding to a {@code <column>} element in
 * the XML schema. Captures the column's SQL name, type, size, nullability, default/check/enum
 * constraints, and (for {@code array} columns) the element type.
 */
public class Column {
  private final String name;
  private final ColumnType type;
  private final int length;
  private final int scale;
  private final boolean required;
  private final String checkConstraint;
  private final Map<DatabaseType, String> databaseChecks;
  private final String defaultConstraint;
  private final String generated;
  private final String minValue;
  private final String maxValue;
  private final String enumType;
  private final ColumnType elementType;

  /**
   * Creates a column with no length/scale-related constraints, check constraint, default value, or
   * enum type.
   *
   * @param name the column's SQL name
   * @param type the column's data type
   * @param length the column's length (for sized types such as {@code varchar} or {@code char})
   * @param required whether the column is {@code NOT NULL}
   */
  public Column(String name, ColumnType type, int length, boolean required) {
    this.name = name;
    this.type = type;
    this.length = length;
    this.scale = 0;
    this.required = required;
    this.checkConstraint = null;
    this.databaseChecks = Collections.emptyMap();
    this.defaultConstraint = null;
    this.generated = null;
    this.minValue = null;
    this.maxValue = null;
    this.enumType = null;
    this.elementType = null;
  }

  /**
   * Creates a column with a raw SQL check constraint.
   *
   * @param name the column's SQL name
   * @param type the column's data type
   * @param length the column's length (for sized types such as {@code varchar} or {@code char})
   * @param required whether the column is {@code NOT NULL}
   * @param checkConstraint a raw SQL check-constraint expression applied to the column
   */
  public Column(
      String name, ColumnType type, int length, boolean required, String checkConstraint) {
    this.name = name;
    this.type = type;
    this.length = length;
    this.scale = 0;
    this.required = required;
    this.checkConstraint = checkConstraint;
    this.databaseChecks = Collections.emptyMap();
    this.defaultConstraint = null;
    this.generated = null;
    this.minValue = null;
    this.maxValue = null;
    this.enumType = null;
    this.elementType = null;
  }

  /**
   * Creates a fully-specified column.
   *
   * @param name the column's SQL name
   * @param type the column's data type
   * @param length the column's length (for sized types such as {@code varchar} or {@code char})
   * @param scale the column's decimal scale (for {@code decimal} columns)
   * @param required whether the column is {@code NOT NULL}
   * @param checkConstraint a raw SQL check-constraint expression applied to the column
   * @param defaultConstraint the column's default value expression, or {@code null} for none
   * @param generated the generated-column expression, or {@code null} if not a generated column
   * @param minValue the minimum allowed value, enforced via a generated check constraint
   * @param maxValue the maximum allowed value, enforced via a generated check constraint
   * @param enumType the name of the {@link EnumType} this column's values are restricted to, for
   *     {@code enum} columns
   * @param elementType the element type of the column, for {@code array} columns
   */
  public Column(
      String name,
      ColumnType type,
      int length,
      int scale,
      boolean required,
      String checkConstraint,
      String defaultConstraint,
      String generated,
      String minValue,
      String maxValue,
      String enumType,
      ColumnType elementType) {
    this(
        name,
        type,
        length,
        scale,
        required,
        checkConstraint,
        Collections.emptyMap(),
        defaultConstraint,
        generated,
        minValue,
        maxValue,
        enumType,
        elementType);
  }

  /**
   * Creates a fully-specified column that also carries database-specific check constraints.
   *
   * @param name the column's SQL name
   * @param type the column's data type
   * @param length the column's length (for sized types such as {@code varchar} or {@code char})
   * @param scale the column's decimal scale (for {@code decimal} columns)
   * @param required whether the column is {@code NOT NULL}
   * @param checkConstraint the generic check-constraint expression, used for any database without
   *     an entry in {@code databaseChecks}; {@code null} for none
   * @param databaseChecks check-constraint expressions that apply to one database only and take
   *     precedence over {@code checkConstraint} for it; may be empty, never {@code null}
   * @param defaultConstraint the column's default value expression, or {@code null} for none
   * @param generated the generated-column expression, or {@code null} if not a generated column
   * @param minValue the minimum allowed value, enforced via a generated check constraint
   * @param maxValue the maximum allowed value, enforced via a generated check constraint
   * @param enumType the name of the {@link EnumType} this column's values are restricted to, for
   *     {@code enum} columns
   * @param elementType the element type of the column, for {@code array} columns
   */
  public Column(
      String name,
      ColumnType type,
      int length,
      int scale,
      boolean required,
      String checkConstraint,
      Map<DatabaseType, String> databaseChecks,
      String defaultConstraint,
      String generated,
      String minValue,
      String maxValue,
      String enumType,
      ColumnType elementType) {
    this.name = name;
    this.type = type;
    this.length = length;
    this.scale = scale;
    this.required = required;
    this.checkConstraint = checkConstraint;
    this.databaseChecks =
        databaseChecks.isEmpty()
            ? Collections.emptyMap()
            : Collections.unmodifiableMap(new EnumMap<>(databaseChecks));
    this.defaultConstraint = defaultConstraint;
    this.generated = generated;
    this.minValue = minValue;
    this.maxValue = maxValue;
    this.enumType = enumType;
    this.elementType = elementType;
  }

  /** Returns the column's SQL name. */
  public String getName() {
    return name;
  }

  /** Returns the column's data type. */
  public ColumnType getType() {
    return type;
  }

  /** Returns the column's length, for sized types such as {@code varchar} or {@code char}. */
  public int getLength() {
    return length;
  }

  /** Returns the column's decimal scale, for {@code decimal} columns. */
  public int getScale() {
    return scale;
  }

  /** Returns whether the column is {@code NOT NULL}. */
  public boolean isRequired() {
    return required;
  }

  /**
   * Returns the generic check-constraint expression: the one that applies to every database without
   * a check of its own, or {@code null} if there is none. See {@link
   * #getCheckConstraint(DatabaseType)} for the check that applies to a given database.
   */
  public String getCheckConstraint() {
    return checkConstraint;
  }

  /**
   * Returns the check-constraint expression that applies to the given database: the check declared
   * for that database if there is one, otherwise the generic check.
   *
   * @param databaseType the database being generated for
   * @return the check expression, or {@code null} if neither exists
   */
  public String getCheckConstraint(DatabaseType databaseType) {
    String specific = databaseChecks.get(databaseType);

    return specific != null ? specific : checkConstraint;
  }

  /** Returns the checks that apply to a single database, which override the generic check. */
  public Map<DatabaseType, String> getDatabaseChecks() {
    return databaseChecks;
  }

  /** Returns the column's default value expression, or {@code null} for none. */
  public String getDefaultConstraint() {
    return defaultConstraint;
  }

  /** Returns the generated-column expression, or {@code null} if not a generated column. */
  public String getGenerated() {
    return generated;
  }

  /** Returns the minimum allowed value, enforced via a generated check constraint. */
  public String getMinValue() {
    return minValue;
  }

  /** Returns the maximum allowed value, enforced via a generated check constraint. */
  public String getMaxValue() {
    return maxValue;
  }

  /** Returns the name of the {@link EnumType} this column's values are restricted to. */
  public String getEnumType() {
    return enumType;
  }

  /** Returns the element type of the column, for {@code array} columns. */
  public ColumnType getElementType() {
    return elementType;
  }

  /**
   * Determines whether this column needs a generated SQL check constraint, based on its check
   * expression, min/max values, enum type restriction, or (when the given {@link BooleanMode} is
   * not {@link BooleanMode#NATIVE}) its being a boolean column.
   *
   * @param booleanMode the boolean representation mode in effect for SQL generation
   * @return {@code true} if a check constraint must be generated for this column
   */
  public boolean needsCheckConstraints(BooleanMode booleanMode) {
    return checkConstraint != null
        || !databaseChecks.isEmpty()
        || minValue != null
        || maxValue != null
        || enumType != null
        || (type == ColumnType.BOOLEAN && booleanMode != BooleanMode.NATIVE);
  }

  /** Returns whether this column has a minimum and/or maximum value restriction. */
  public boolean hasMinOrMaxValue() {
    return minValue != null || maxValue != null;
  }

  /**
   * Parses a {@code boolean} column's {@code default} attribute value.
   *
   * <p>Recognizes the truthy spellings {@code true/1/yes/on} and falsy spellings {@code
   * false/0/no/off} (trimmed, case-insensitive), and treats the sentinel value {@code "null"} as
   * meaning "no default constraint at all" (distinct from the attribute being absent, which callers
   * represent by never invoking this method). Any other value is rejected.
   *
   * @param value the raw {@code default} attribute value; never {@code null}
   * @return {@link Optional#empty()} for the {@code "null"} sentinel, otherwise the parsed boolean
   * @throws IllegalArgumentException if {@code value} is not a recognized boolean spelling or the
   *     {@code "null"} sentinel
   */
  public static Optional<Boolean> parseBooleanDefault(String value) {
    String trimmed = value.trim();

    if (trimmed.equalsIgnoreCase("null")) {
      return Optional.empty();
    }

    switch (trimmed.toLowerCase()) {
      case "true":
      case "1":
      case "yes":
      case "on":
        return Optional.of(Boolean.TRUE);
      case "false":
      case "0":
      case "no":
      case "off":
        return Optional.of(Boolean.FALSE);
      default:
        throw new IllegalArgumentException("Unrecognized boolean default value: '" + value + "'");
    }
  }
}
