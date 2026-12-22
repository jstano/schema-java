package com.stano.schema.model;

import java.net.URL;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.commons.collections4.map.CaseInsensitiveMap;

/**
 * The root of the in-memory schema model, corresponding to the {@code <database>} root element of
 * the XML schema format. Aggregates all top-level definitions parsed from a schema file — tables,
 * views, functions, procedures, enum types, and raw SQL fragments — along with schema-wide
 * generation settings such as {@link ForeignKeyMode} and {@link BooleanMode}.
 */
public class Schema {
  private static final java.util.regex.Pattern GENERATED_CLAUSE =
      java.util.regex.Pattern.compile(
          "^generated\\s+(always|by|as)\\b", java.util.regex.Pattern.CASE_INSENSITIVE);

  private final URL schemaURL;
  private final List<Table> tables = new ArrayList<>();
  private final List<View> views = new ArrayList<>();
  private final List<Function> functions = new ArrayList<>();
  private final List<Procedure> procedures = new ArrayList<>();
  private final List<OtherSql> otherSql = new ArrayList<>();
  private final Map<String, Table> tableMap = new CaseInsensitiveMap<>();
  private final Map<String, EnumType> enumTypes = new HashMap<>();
  private ForeignKeyMode foreignKeyMode = ForeignKeyMode.RELATIONS;
  private BooleanMode booleanMode = BooleanMode.NATIVE;
  private boolean caseSensitiveText = true;

  /**
   * Creates an empty schema backed by the given source URL.
   *
   * @param schemaURL the location the schema was (or will be) loaded from
   */
  public Schema(URL schemaURL) {
    this.schemaURL = schemaURL;
  }

  /** Returns the location the schema was loaded from. */
  public URL getSchemaURL() {
    return schemaURL;
  }

  /** Returns how foreign keys declared via relations should be enforced in generated SQL. */
  public ForeignKeyMode getForeignKeyMode() {
    return foreignKeyMode;
  }

  /** Sets how foreign keys declared via relations should be enforced in generated SQL. */
  public void setForeignKeyMode(ForeignKeyMode foreignKeyMode) {
    this.foreignKeyMode = foreignKeyMode;
  }

  /** Returns how boolean columns should be represented in generated SQL. */
  public BooleanMode getBooleanMode() {
    return booleanMode;
  }

  /** Sets how boolean columns should be represented in generated SQL. */
  public void setBooleanMode(BooleanMode booleanMode) {
    this.booleanMode = booleanMode;
  }

  /** Returns whether text columns/comparisons are treated as case-sensitive. */
  public boolean isCaseSensitiveText() {
    return caseSensitiveText;
  }

  /** Sets whether text columns/comparisons are treated as case-sensitive. */
  public void setCaseSensitiveText(boolean caseSensitiveText) {
    this.caseSensitiveText = caseSensitiveText;
  }

  /** Returns all tables defined in the schema. */
  public List<Table> getTables() {
    return Collections.unmodifiableList(tables);
  }

  /**
   * The table a reference names. {@code schema.table} names that table exactly; a bare name means
   * the table in {@code public}, or else the only table of that name in any schema.
   */
  public Table getTable(String name) {
    return getOptionalTable(name)
        .orElseThrow(
            () ->
                new IllegalStateException(
                    String.format("Unable to locate a table with the name '%s'", name)));
  }

  public Optional<Table> getOptionalTable(String name) {
    String schemaName = QualifiedName.schemaOf(name);
    if (schemaName != null) {
      return Optional.ofNullable(tableMap.get(name));
    }

    Table inPublic = tableMap.get("public." + name);
    if (inPublic != null) {
      return Optional.of(inPublic);
    }

    List<Table> matches =
        tables.stream().filter(table -> table.getName().equalsIgnoreCase(name)).toList();
    return matches.size() == 1 ? Optional.of(matches.get(0)) : Optional.empty();
  }

  /** As {@link #getOptionalTable}, but a bare name means {@code fromSchema}'s table first. */
  public Optional<Table> getOptionalTable(String name, String fromSchema) {
    if (QualifiedName.schemaOf(name) == null) {
      Table sibling = tableMap.get(mapKey(fromSchema, name));
      if (sibling != null) {
        return Optional.of(sibling);
      }
    }
    return getOptionalTable(name);
  }

  private static String mapKey(String schemaName, String tableName) {
    return (schemaName == null ? "public" : schemaName) + "." + tableName;
  }

  /** Returns all views defined in the schema, regardless of database type. */
  public List<View> getViews() {
    return Collections.unmodifiableList(new ArrayList<>(views));
  }

  /**
   * Returns the views applicable to a given database type: for each distinct view name, prefers the
   * database-specific definition (matching {@code databaseType}) over a generic, database-agnostic
   * definition (declared with no {@code databaseType}).
   *
   * @param databaseType the database type to resolve views for
   * @return the resolved, de-duplicated list of views, in original declaration order
   */
  public List<View> getViews(DatabaseType databaseType) {
    Map<String, View> viewMap = new HashMap<>();

    views.stream()
        .filter(view -> view.getDatabaseType() == databaseType)
        .forEach(
            view -> {
              viewMap.put(viewKey(view), view);
            });

    views.stream()
        .filter(view -> view.getDatabaseType() == null)
        .forEach(
            view -> {
              String viewName = viewKey(view);

              if (!viewMap.containsKey(viewName)) {
                viewMap.put(viewName, view);
              }
            });

    return Collections.unmodifiableList(
        views.stream()
            .map(Schema::viewKey)
            .distinct()
            .map(viewMap::get)
            .filter(Objects::nonNull)
            .collect(Collectors.toList()));
  }

  /** Returns all enum types defined in the schema. */
  private static String viewKey(View view) {
    return view.getQualifiedName().toLowerCase();
  }

  public Collection<EnumType> getEnumTypes() {
    return enumTypes.values();
  }

  /**
   * Looks up an enum type by name.
   *
   * @param typeName the enum type's name
   * @return the matching enum type
   * @throws IllegalStateException if no enum type with the given name exists
   */
  public EnumType getEnumType(String typeName) {
    EnumType enumType = enumTypes.get(typeName);

    if (enumType != null) {
      return enumType;
    }

    throw new IllegalStateException(
        String.format("Unable to locate an enum type with name '%s'", typeName));
  }

  /**
   * Adds the indexes {@link Table#getForeignKeyIndexes()} calls for to every table, so the create
   * path and a schema diff both see them as ordinary indexes. Run it on <em>both</em> schemas
   * before diffing, or the migration would drop (or add) every one of them. Idempotent.
   */
  public void addForeignKeyIndexes() {
    for (Table table : tables) {
      for (Key index : table.getForeignKeyIndexes()) {
        table.addIndex(index);
      }
    }
  }

  /**
   * Adds a table to the schema, indexing it by name for later lookup.
   *
   * @param table the table to add
   */
  public void addTable(Table table) {
    tables.add(table);
    tableMap.put(mapKey(table.getSchemaName(), table.getName()), table);
  }

  /**
   * Adds a view to the schema.
   *
   * @param view the view to add
   */
  public void addView(View view) {
    views.add(view);
  }

  /**
   * Adds an enum type to the schema, indexing it by name for later lookup.
   *
   * @param enumType the enum type to add
   */
  public void addEnumType(EnumType enumType) {
    enumTypes.put(enumType.getName(), enumType);
  }

  /**
   * Adds a function to the schema.
   *
   * @param function the function to add
   */
  public void addFunction(Function function) {
    this.functions.add(function);
  }

  /** Returns all functions defined in the schema. */
  public List<Function> getFunctions() {
    return Collections.unmodifiableList(new ArrayList<>(functions));
  }

  /**
   * Adds a procedure to the schema.
   *
   * @param procedure the procedure to add
   */
  public void addProcedure(Procedure procedure) {
    this.procedures.add(procedure);
  }

  /** Returns all procedures defined in the schema. */
  public List<Procedure> getProcedures() {
    return Collections.unmodifiableList(new ArrayList<>(procedures));
  }

  /**
   * Adds a raw SQL fragment to the schema.
   *
   * @param otherSql the SQL fragment to add
   */
  public void addOtherSql(OtherSql otherSql) {
    this.otherSql.add(otherSql);
  }

  /** Returns all raw SQL fragments ({@code <otherSql>} elements) defined in the schema. */
  public List<OtherSql> getOtherSql() {
    return Collections.unmodifiableList(new ArrayList<>(otherSql));
  }

  /**
   * Reports constructs that are accepted but have no effect, so are most likely mistakes: an {@code
   * enumType} on a column that is not an enum, and an {@code elementType} on a column that is not
   * an array. Unlike {@link #validate()}, these never prevent generation.
   *
   * @return a list of human-readable warning messages; empty if there is nothing to warn about
   */
  public List<String> warnings() {
    List<String> warnings = new ArrayList<>();

    for (Table table : tables) {
      for (Column column : table.getColumns()) {
        if (column.getEnumType() != null && column.getType() != ColumnType.ENUM) {
          warnings.add(
              String.format(
                  "WARNING: %s.%s is a %s column, so its enumType '%s' is ignored",
                  table.getName(), column.getName(), column.getType(), column.getEnumType()));
        }

        if (column.getElementType() != null && column.getType() != ColumnType.ARRAY) {
          warnings.add(
              String.format(
                  "WARNING: %s.%s is a %s column, so its elementType '%s' is ignored",
                  table.getName(), column.getName(), column.getType(), column.getElementType()));
        }
      }
    }

    return warnings;
  }

  /**
   * Validates cross-table integrity rules that cannot be checked while a single table is being
   * built: duplicate table names, tables with more than one identity column, that no {@link
   * RelationType#SETNULL} relation targets a required (non-nullable) column, enum columns with no
   * {@code enumType} or one naming an undeclared enum, decimal columns with no length or a scale
   * above it, array columns with no {@code elementType}, boolean columns with an unrecognized
   * {@code default} value, and char/varchar columns with no positive length.
   *
   * @return a list of human-readable error messages; empty if the schema is valid
   */
  public List<String> validate() {
    List<String> errors = new ArrayList<String>();

    Map<String, String> seenTableNames = new HashMap<>();
    for (Table table : tables) {
      String nameLower = table.getQualifiedName().toLowerCase();

      if (seenTableNames.containsKey(nameLower)) {
        errors.add(
            String.format(
                "ERROR: duplicate table name '%s'; table names must be unique within a schema"
                    + " (comparison is case-insensitive)",
                table.getName()));
      } else {
        seenTableNames.put(nameLower, table.getName());
      }
    }

    for (Table table : tables) {
      List<String> identityColumns =
          table.getColumns().stream()
              .filter(
                  c -> c.getType() == ColumnType.SEQUENCE || c.getType() == ColumnType.LONGSEQUENCE)
              .map(Column::getName)
              .collect(Collectors.toList());

      if (identityColumns.size() > 1) {
        errors.add(
            String.format(
                "ERROR: table %s has more than one identity column (%s); a table may have at most"
                    + " one sequence/longsequence column",
                table.getName(), String.join(", ", identityColumns)));
      }

      for (Column column : table.getColumns()) {
        if (column.getGenerated() == null) {
          continue;
        }

        if (GENERATED_CLAUSE.matcher(column.getGenerated().trim()).find()) {
          errors.add(
              String.format(
                  "ERROR: %s.%s has generated='%s'; `generated` must be the bare expression (e.g."
                      + " \"price * qty\"), not a full clause",
                  table.getName(), column.getName(), column.getGenerated()));
        }

        if (column.getDefaultConstraint() != null) {
          errors.add(
              String.format(
                  "ERROR: %s.%s is a generated column and cannot also have a default",
                  table.getName(), column.getName()));
        }
      }

      Set<String> seenColumnNames = new HashSet<>();
      for (Column column : table.getColumns()) {
        if (!seenColumnNames.add(column.getName().toLowerCase())) {
          errors.add(
              String.format(
                  "ERROR: table %s has duplicate column name '%s'; column names must be unique"
                      + " within a table (comparison is case-insensitive)",
                  table.getName(), column.getName()));
        }
      }

      for (Key key : table.getKeys()) {
        validateKeyColumns(errors, table, "a key", key);
      }
      for (Key key : table.getIndexes()) {
        validateKeyColumns(errors, table, "an index", key);
      }

      for (Relation relation : table.getRelations()) {
        for (ColumnPair pair : relation.getColumnPairs()) {
          String fromColumnName = pair.getFromColumnName();
          Column fromColumn = table.getColumn(fromColumnName);

          if (fromColumn == null) {
            errors.add(
                String.format(
                    "ERROR: %s.%s does not exist. The %s.%s relation refers to it as the source"
                        + " column",
                    table.getName(),
                    fromColumnName,
                    relation.getToTableName(),
                    pair.getToColumnName()));
          } else if (relation.getType() == RelationType.SETNULL && fromColumn.isRequired()) {
            errors.add(
                String.format(
                    "ERROR: %s.%s is required. The %s.%s relation specifies setnull, which is not"
                        + " allowed",
                    table.getName(),
                    fromColumnName,
                    relation.getToTableName(),
                    pair.getToColumnName()));
          }
        }

        Optional<Table> target = getOptionalTable(relation.getToTableName());
        if (target.isEmpty()) {
          errors.add(
              String.format(
                  "ERROR: %s.%s has a relation to '%s' which does not exist",
                  table.getName(), relation.getFromColumnName(), relation.getToTableName()));
        } else {
          for (ColumnPair pair : relation.getColumnPairs()) {
            if (target.get().getColumn(pair.getToColumnName()) == null) {
              errors.add(
                  String.format(
                      "ERROR: %s.%s has a relation to %s.%s, but %s has no column '%s'",
                      table.getName(),
                      pair.getFromColumnName(),
                      relation.getToTableName(),
                      pair.getToColumnName(),
                      target.get().getName(),
                      pair.getToColumnName()));
            }
          }
        }
      }

      for (Column column : table.getColumns()) {
        if (column.getType() == ColumnType.ENUM && column.getEnumType() == null) {
          errors.add(
              String.format(
                  "ERROR: %s.%s is an enum column but has no enumType",
                  table.getName(), column.getName()));
        }

        if (column.getType() == ColumnType.ENUM
            && column.getEnumType() != null
            && !enumTypes.containsKey(column.getEnumType())) {
          errors.add(
              String.format(
                  "ERROR: %s.%s is an enum column with enumType '%s', which is not a declared enum",
                  table.getName(), column.getName(), column.getEnumType()));
        }

        if (column.getType() == ColumnType.DECIMAL) {
          if (column.getLength() <= 0) {
            errors.add(
                String.format(
                    "ERROR: %s.%s is a decimal column with no length (or length <= 0); the length"
                        + " attribute is the precision and must be greater than zero",
                    table.getName(), column.getName()));
          } else if (column.getScale() > column.getLength()) {
            errors.add(
                String.format(
                    "ERROR: %s.%s is a decimal column with scale %d greater than its length %d",
                    table.getName(), column.getName(), column.getScale(), column.getLength()));
          }
        }

        if (column.getType() == ColumnType.ARRAY && column.getElementType() == null) {
          errors.add(
              String.format(
                  "ERROR: %s.%s is an array column but has no elementType",
                  table.getName(), column.getName()));
        }

        if (column.getType() == ColumnType.BOOLEAN && column.getDefaultConstraint() != null) {
          try {
            Column.parseBooleanDefault(column.getDefaultConstraint());
          } catch (IllegalArgumentException e) {
            errors.add(
                String.format(
                    "ERROR: %s.%s has default '%s', which is not a recognized boolean value"
                        + " (expected true/false, 1/0, yes/no, on/off, or 'null' for no default)",
                    table.getName(), column.getName(), column.getDefaultConstraint()));
          }
        }

        if ((column.getType() == ColumnType.CHAR || column.getType() == ColumnType.VARCHAR)
            && column.getLength() <= 0) {
          errors.add(
              String.format(
                  "ERROR: %s.%s is a %s column with no length (or length <= 0); a length attribute"
                      + " greater than zero is required",
                  table.getName(), column.getName(), column.getType()));
        }
      }
    }

    return errors;
  }

  private static void validateKeyColumns(List<String> errors, Table table, String kind, Key key) {
    for (KeyColumn keyColumn : key.getColumns()) {
      if (table.getColumn(keyColumn.getName()) == null) {
        errors.add(
            String.format(
                "ERROR: table %s has %s on column '%s', which does not exist",
                table.getName(), kind, keyColumn.getName()));
      }
    }
  }

  /** Sorts the schema's tables in place, alphabetically by table name. */
  public void sortTablesByName() {
    tables.sort(Comparator.comparing(Table::getName));
  }

  /**
   * Derives the reverse (parent-to-child) side of every relation and attaches it to the referenced
   * parent table's {@linkplain Table#getReverseRelations() reverse relations} list. A relation
   * whose target table does not exist is skipped, so {@link #validate()} can report it.
   */
  public void buildReverseRelations() {
    resolveRelations();

    for (Table table : tables) {
      for (Relation relation : table.getRelations()) {
        // A relation to a missing table has no parent to attach to; validate() reports it.
        getOptionalTable(relation.getToTableName())
            .ifPresent(
                parentTable ->
                    parentTable.getReverseRelations().add(buildReverseRelation(relation)));
      }
    }
  }

  /**
   * Rewrites both ends of every relation to {@link Table#getQualifiedName()}, so that whatever
   * reads a relation later doesn't need to know which schema a bare name was written in.
   */
  private void resolveRelations() {
    for (Table table : tables) {
      List<Relation> relations = table.getRelations();
      for (int i = 0; i < relations.size(); i++) {
        Relation relation = relations.get(i);
        String toTableName =
            getOptionalTable(relation.getToTableName(), table.getSchemaName())
                .map(Table::getQualifiedName)
                .orElse(relation.getToTableName());
        relations.set(i, relation.between(table.getQualifiedName(), toTableName));
      }
    }
  }

  private static Relation buildReverseRelation(Relation relation) {
    if (relation.isComposite()) {
      List<ColumnPair> reversedPairs =
          relation.getColumnPairs().stream()
              .map(pair -> new ColumnPair(pair.getToColumnName(), pair.getFromColumnName()))
              .collect(Collectors.toList());
      return Relation.composite(
          relation.getToTableName(),
          relation.getFromTableName(),
          reversedPairs,
          relation.getType(),
          false);
    }
    return new Relation(
        relation.getToTableName(),
        relation.getToColumnName(),
        relation.getFromTableName(),
        relation.getFromColumnName(),
        relation.getType(),
        false);
  }
}
