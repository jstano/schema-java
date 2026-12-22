package com.stano.schema.diff;

import com.stano.schema.diff.change.AddColumnChange;
import com.stano.schema.diff.change.AddConstraintChange;
import com.stano.schema.diff.change.AddEnumTypeChange;
import com.stano.schema.diff.change.AddFunctionChange;
import com.stano.schema.diff.change.AddInitialDataChange;
import com.stano.schema.diff.change.AddKeyChange;
import com.stano.schema.diff.change.AddOtherSqlChange;
import com.stano.schema.diff.change.AddProcedureChange;
import com.stano.schema.diff.change.AddRelationChange;
import com.stano.schema.diff.change.AddSchemaChange;
import com.stano.schema.diff.change.AddTableChange;
import com.stano.schema.diff.change.AddTriggerChange;
import com.stano.schema.diff.change.AddViewChange;
import com.stano.schema.diff.change.ChangeKeyCompressionChange;
import com.stano.schema.diff.change.DropColumnChange;
import com.stano.schema.diff.change.DropConstraintChange;
import com.stano.schema.diff.change.DropEnumTypeChange;
import com.stano.schema.diff.change.DropFunctionChange;
import com.stano.schema.diff.change.DropInitialDataChange;
import com.stano.schema.diff.change.DropKeyChange;
import com.stano.schema.diff.change.DropOtherSqlChange;
import com.stano.schema.diff.change.DropProcedureChange;
import com.stano.schema.diff.change.DropRelationChange;
import com.stano.schema.diff.change.DropTableChange;
import com.stano.schema.diff.change.DropTriggerChange;
import com.stano.schema.diff.change.DropViewChange;
import com.stano.schema.diff.change.ModifyColumnChange;
import com.stano.schema.diff.change.ModifyEnumTypeChange;
import com.stano.schema.model.Column;
import com.stano.schema.model.ColumnPair;
import com.stano.schema.model.Constraint;
import com.stano.schema.model.DatabaseType;
import com.stano.schema.model.EnumType;
import com.stano.schema.model.EnumValue;
import com.stano.schema.model.Function;
import com.stano.schema.model.InitialData;
import com.stano.schema.model.Key;
import com.stano.schema.model.KeyType;
import com.stano.schema.model.OtherSql;
import com.stano.schema.model.OtherSqlOrder;
import com.stano.schema.model.Procedure;
import com.stano.schema.model.QualifiedName;
import com.stano.schema.model.Relation;
import com.stano.schema.model.Schema;
import com.stano.schema.model.Table;
import com.stano.schema.model.Trigger;
import com.stano.schema.model.View;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Compares two {@link Schema} objects and produces an ordered {@link ChangeSet} describing the
 * structural differences between them.
 *
 * <p>Matching between the old and new schema is done by name: tables, columns, views, and keys are
 * matched by their name (and, for functions/procedures, by name plus {@code DatabaseType}); keys,
 * constraints, and relations are matched structurally (e.g. by column list, SQL text, or from/to
 * table and column) rather than by an identifier. Anything present in {@code oldSchema} but absent
 * from {@code newSchema} (by these matching rules) is reported as a drop; anything present in
 * {@code newSchema} but absent from {@code oldSchema} is reported as an add.
 *
 * <p>When a dropped column has no like-named counterpart in the new table but a same-typed,
 * otherwise-unmatched column exists there, its name is recorded as a rename candidate on the
 * resulting {@code DropColumnChange} (see {@link
 * com.stano.schema.diff.change.DropColumnChange#getRenameCandidates()}) as a hint for callers. This
 * is advisory only: the engine does not itself emit {@code RenameColumnChange} or {@code
 * RenameTableChange} instances — a same-named column/table is always treated as unchanged (or, if
 * its definition differs, as a {@code ModifyColumnChange}), and a removed name paired with an added
 * name is always reported as a separate drop and add rather than collapsed into a rename.
 *
 * <p>Views, functions, and procedures whose SQL text differs between the two schemas are reported
 * as a drop of the old definition followed by an add of the new one, rather than as a modify.
 */
public class SchemaDiffEngine {

  /**
   * Compares {@code oldSchema} against {@code newSchema} and returns the ordered set of changes
   * needed to transform the former into the latter.
   *
   * <p>Changes are emitted in two phases so that dependent objects are removed before their
   * dependencies and created after theirs: a drop phase, in the order views, functions, procedures,
   * relations, keys, constraints, columns, then tables; followed by an add phase, in the order
   * tables, columns, column modifications, keys, constraints, relations, functions, procedures,
   * then views. Enum types, triggers, {@code other_sql} and initial data are also diffed: enum
   * types and {@code other_sql} are added before tables, enum types are dropped last, triggers are
   * added after views, and initial data is added last.
   *
   * @param oldSchema the baseline schema (the "before" state)
   * @param newSchema the target schema (the "after" state)
   * @return an ordered {@link ChangeSet} of the differences, empty if the schemas are equivalent
   */
  public ChangeSet diff(Schema oldSchema, Schema newSchema) {
    ChangeSet changeSet = new ChangeSet();

    // Drop phase: views → functions → procedures → relations → keys → constraints → columns →
    // tables
    dropViews(changeSet, oldSchema, newSchema);
    dropFunctions(changeSet, oldSchema, newSchema);
    dropProcedures(changeSet, oldSchema, newSchema);
    dropRelations(changeSet, oldSchema, newSchema);
    dropKeys(changeSet, oldSchema, newSchema);
    dropConstraints(changeSet, oldSchema, newSchema);
    dropColumns(changeSet, oldSchema, newSchema);
    dropTables(changeSet, oldSchema, newSchema);
    dropTriggers(changeSet, oldSchema, newSchema);
    dropOtherSql(changeSet, oldSchema, newSchema);
    dropInitialData(changeSet, oldSchema, newSchema);

    // Add phase: tables → columns → modify → keys → constraints → relations → functions →
    // procedures → views
    // Enum types and top-of-file other_sql go first - tables and columns may depend on them.
    addSchemas(changeSet, oldSchema, newSchema);
    addEnumTypes(changeSet, oldSchema, newSchema);
    addOtherSql(changeSet, oldSchema, newSchema, OtherSqlOrder.TOP);
    addTables(changeSet, oldSchema, newSchema);
    addColumns(changeSet, oldSchema, newSchema);
    modifyColumns(changeSet, oldSchema, newSchema);
    changeKeyCompression(changeSet, oldSchema, newSchema);
    addKeys(changeSet, oldSchema, newSchema);
    addConstraints(changeSet, oldSchema, newSchema);
    addRelations(changeSet, oldSchema, newSchema);
    addFunctions(changeSet, oldSchema, newSchema);
    addProcedures(changeSet, oldSchema, newSchema);
    addViews(changeSet, oldSchema, newSchema);
    addTriggers(changeSet, oldSchema, newSchema);
    // Last: initial data rows reference columns and keys that must already exist.
    addInitialData(changeSet, oldSchema, newSchema);
    // Bottom-of-file other_sql comes after everything else, as in a fresh install.
    addOtherSql(changeSet, oldSchema, newSchema, OtherSqlOrder.BOTTOM);
    // Enum drops go last of all: Postgres can't DROP TYPE while a column still uses it, and columns
    // that move off a dropped enum are only retyped by modifyColumns in the add phase.
    dropEnumTypes(changeSet, oldSchema, newSchema);

    return changeSet;
  }

  private void dropViews(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Set<ViewKey> rebuild = viewsToRebuild(oldSchema, newSchema);
    // Dependents first: a view can't be dropped while another view still reads it.
    for (View view : byDepth(oldSchema.getViews(), rebuild, false)) {
      changeSet.addChange(new DropViewChange(view.getQualifiedName(), view.getDatabaseType()));
    }
  }

  private void dropRelations(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Table> newTablesByName = indexTablesByName(newSchema);
    for (Table oldTable : oldSchema.getTables()) {
      Table newTable = newTablesByName.get(oldTable.getQualifiedName());
      // A dropped table loses all its relations first: otherwise dropping the table it references
      // fails whenever that one happens to be dropped before it.
      List<Relation> keptRelations = newTable == null ? List.of() : newTable.getRelations();

      // Ordinal is the relation's 1-based position in the table's relation list, matching the
      // create path's `fk_<table><n>` numbering, so the migration generator can reproduce the
      // exact name of the constraint it's dropping.
      List<Relation> oldRelations = oldTable.getRelations();
      for (int i = 0; i < oldRelations.size(); i++) {
        Relation oldRelation = oldRelations.get(i);
        if (!containsRelation(keptRelations, oldRelation)) {
          changeSet.addChange(new DropRelationChange(oldRelation, i + 1));
        }
      }
    }
  }

  private void dropKeys(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Table> newTablesByName = indexTablesByName(newSchema);
    for (Table oldTable : oldSchema.getTables()) {
      Table newTable = newTablesByName.get(oldTable.getQualifiedName());
      if (newTable == null) {
        continue;
      }

      // Ordinal counts only siblings of the same category (unique keys among unique keys,
      // indexes among indexes) in list order - matching how the create path numbers
      // `ak_<table><n>`/`ix_<table><n>` - so the migration generator can reproduce the exact
      // same name for the object it's dropping.
      int uniqueOrdinal = 0;
      for (Key oldKey : oldTable.getKeys()) {
        if (oldKey.getType() == KeyType.UNIQUE) {
          uniqueOrdinal++;
        }
        if (!keyExistsIn(oldKey, newTable.getKeys())
            && !keyExistsIn(oldKey, newTable.getIndexes())) {
          changeSet.addChange(
              new DropKeyChange(oldTable.getQualifiedName(), oldKey, uniqueOrdinal));
        }
      }

      int indexOrdinal = 0;
      for (Key oldKey : oldTable.getIndexes()) {
        if (oldKey.getType() == KeyType.INDEX) {
          indexOrdinal++;
        }
        if (!keyExistsIn(oldKey, newTable.getKeys())
            && !keyExistsIn(oldKey, newTable.getIndexes())) {
          changeSet.addChange(new DropKeyChange(oldTable.getQualifiedName(), oldKey, indexOrdinal));
        }
      }
    }
  }

  private void dropConstraints(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Table> newTablesByName = indexTablesByName(newSchema);
    for (Table oldTable : oldSchema.getTables()) {
      Table newTable = newTablesByName.get(oldTable.getQualifiedName());
      if (newTable == null) {
        continue;
      }
      for (Constraint oldConstraint : oldTable.getConstraints()) {
        if (!containsConstraint(newTable.getConstraints(), oldConstraint)) {
          changeSet.addChange(
              new DropConstraintChange(
                  oldTable.getQualifiedName(),
                  oldConstraint.getName(),
                  oldConstraint.getDatabaseType()));
        }
      }
    }
  }

  private void dropColumns(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Table> newTablesByName = indexTablesByName(newSchema);
    for (Table oldTable : oldSchema.getTables()) {
      Table newTable = newTablesByName.get(oldTable.getQualifiedName());
      if (newTable == null) {
        continue;
      }
      Map<String, Column> newColumnsByName = indexColumnsByName(newTable);
      Map<String, Column> oldColumnsByName = indexColumnsByName(oldTable);
      for (Column oldColumn : oldTable.getColumns()) {
        if (!newColumnsByName.containsKey(oldColumn.getName())) {
          List<String> candidates = new ArrayList<>();
          for (Column newColumn : newTable.getColumns()) {
            if (!oldColumnsByName.containsKey(newColumn.getName())
                && newColumn.getType() == oldColumn.getType()) {
              candidates.add(newColumn.getName());
            }
          }
          changeSet.addChange(
              new DropColumnChange(oldTable.getQualifiedName(), oldColumn.getName(), candidates));
        }
      }
    }
  }

  private void dropTables(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Table> newTablesByName = indexTablesByName(newSchema);
    for (Table oldTable : oldSchema.getTables()) {
      if (!newTablesByName.containsKey(oldTable.getQualifiedName())) {
        changeSet.addChange(new DropTableChange(oldTable.getQualifiedName()));
      }
    }
  }

  private void addSchemas(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Set<String> existing = schemaNames(oldSchema);
    for (String schemaName : schemaNames(newSchema)) {
      if (!existing.contains(schemaName)) {
        changeSet.addChange(new AddSchemaChange(schemaName));
      }
    }
  }

  /** The non-default SQL schemas the model puts anything in. */
  private static Set<String> schemaNames(Schema schema) {
    Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    Stream.of(
            schema.getTables().stream().map(Table::getSchemaName),
            schema.getViews().stream().map(View::getSchemaName),
            schema.getFunctions().stream().map(Function::getSchemaName),
            schema.getProcedures().stream().map(Procedure::getSchemaName))
        .flatMap(stream -> stream)
        .filter(name -> name != null && !name.equalsIgnoreCase("public"))
        .forEach(names::add);
    return names;
  }

  private void addTables(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Table> oldTablesByName = indexTablesByName(oldSchema);
    for (Table newTable : newSchema.getTables()) {
      if (!oldTablesByName.containsKey(newTable.getQualifiedName())) {
        changeSet.addChange(new AddTableChange(newTable));
      }
    }
  }

  private void addColumns(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Table> oldTablesByName = indexTablesByName(oldSchema);
    for (Table newTable : newSchema.getTables()) {
      Table oldTable = oldTablesByName.get(newTable.getQualifiedName());
      if (oldTable == null) {
        continue; // AddTableChange creates the table with all its columns
      }
      Map<String, Column> oldColumnsByName = indexColumnsByName(oldTable);
      for (Column newColumn : newTable.getColumns()) {
        if (!oldColumnsByName.containsKey(newColumn.getName())) {
          changeSet.addChange(new AddColumnChange(newTable.getQualifiedName(), newColumn));
        }
      }
    }
  }

  private void modifyColumns(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Table> oldTablesByName = indexTablesByName(oldSchema);
    for (Table newTable : newSchema.getTables()) {
      Table oldTable = oldTablesByName.get(newTable.getQualifiedName());
      if (oldTable == null) {
        continue;
      }
      Map<String, Column> oldColumnsByName = indexColumnsByName(oldTable);
      for (Column newColumn : newTable.getColumns()) {
        Column oldColumn = oldColumnsByName.get(newColumn.getName());
        if (oldColumn != null && !columnsEqual(oldColumn, newColumn)) {
          changeSet.addChange(
              new ModifyColumnChange(newTable.getQualifiedName(), oldColumn, newColumn));
        }
      }
    }
  }

  private void changeKeyCompression(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Table> newTablesByName = indexTablesByName(newSchema);
    for (Table oldTable : oldSchema.getTables()) {
      Table newTable = newTablesByName.get(oldTable.getQualifiedName());
      if (newTable == null) {
        continue;
      }
      // Numbered from the old table: that is what the existing object was named from.
      for (List<Key> oldKeys : List.of(oldTable.getKeys(), oldTable.getIndexes())) {
        Map<KeyType, Integer> ordinals = new EnumMap<>(KeyType.class);
        for (Key oldKey : oldKeys) {
          int ordinal = ordinals.merge(oldKey.getType(), 1, Integer::sum);
          Stream.concat(newTable.getKeys().stream(), newTable.getIndexes().stream())
              .filter(newKey -> keysEqual(oldKey, newKey))
              .findFirst()
              .filter(newKey -> newKey.isCompress() != oldKey.isCompress())
              .ifPresent(
                  newKey ->
                      changeSet.addChange(
                          new ChangeKeyCompressionChange(
                              newTable.getQualifiedName(), newKey, ordinal)));
        }
      }
    }
  }

  private void addKeys(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Table> oldTablesByName = indexTablesByName(oldSchema);
    for (Table newTable : newSchema.getTables()) {
      Table oldTable = oldTablesByName.get(newTable.getQualifiedName());
      if (oldTable == null) {
        // Primary and unique keys are part of AddTableChange; only the indexes are separate.
        int indexOrdinal = 0;
        for (Key newKey : newTable.getIndexes()) {
          if (newKey.getType() == KeyType.INDEX) {
            indexOrdinal++;
          }
          changeSet.addChange(new AddKeyChange(newTable.getQualifiedName(), newKey, indexOrdinal));
        }
        continue;
      }

      // See dropKeys - same per-category ordinal so an added key gets the name the create path
      // would give it.
      int uniqueOrdinal = 0;
      for (Key newKey : newTable.getKeys()) {
        if (newKey.getType() == KeyType.UNIQUE) {
          uniqueOrdinal++;
        }
        if (!keyExistsIn(newKey, oldTable.getKeys())
            && !keyExistsIn(newKey, oldTable.getIndexes())) {
          changeSet.addChange(new AddKeyChange(newTable.getQualifiedName(), newKey, uniqueOrdinal));
        }
      }

      int indexOrdinal = 0;
      for (Key newKey : newTable.getIndexes()) {
        if (newKey.getType() == KeyType.INDEX) {
          indexOrdinal++;
        }
        if (!keyExistsIn(newKey, oldTable.getKeys())
            && !keyExistsIn(newKey, oldTable.getIndexes())) {
          changeSet.addChange(new AddKeyChange(newTable.getQualifiedName(), newKey, indexOrdinal));
        }
      }
    }
  }

  private void addConstraints(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Table> oldTablesByName = indexTablesByName(oldSchema);
    for (Table newTable : newSchema.getTables()) {
      Table oldTable = oldTablesByName.get(newTable.getQualifiedName());
      if (oldTable == null) {
        continue; // constraints are part of AddTableChange
      }
      for (Constraint newConstraint : newTable.getConstraints()) {
        if (!containsConstraint(oldTable.getConstraints(), newConstraint)) {
          changeSet.addChange(new AddConstraintChange(newTable.getQualifiedName(), newConstraint));
        }
      }
    }
  }

  private void addRelations(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Table> oldTablesByName = indexTablesByName(oldSchema);
    for (Table newTable : newSchema.getTables()) {
      Table oldTable = oldTablesByName.get(newTable.getQualifiedName());

      // A brand-new table (no oldTable) still needs its relations emitted - AddTableChange
      // doesn't include them - so compare against an empty list rather than skipping the table.
      List<Relation> oldRelations = oldTable == null ? List.of() : oldTable.getRelations();

      // See dropRelations - same ordinal so an added relation gets the name the create path
      // would give it.
      List<Relation> newRelations = newTable.getRelations();
      for (int i = 0; i < newRelations.size(); i++) {
        Relation newRelation = newRelations.get(i);
        if (!containsRelation(oldRelations, newRelation)) {
          changeSet.addChange(new AddRelationChange(newRelation, i + 1));
        }
      }
    }
  }

  private void addViews(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Set<ViewKey> rebuild = viewsToRebuild(oldSchema, newSchema);
    // Views that are read come first, however the schema happens to declare them.
    for (View view : byDepth(newSchema.getViews(), rebuild, true)) {
      changeSet.addChange(new AddViewChange(view));
    }
  }

  /** A view's identity: one name may have a separate definition per database type. */
  private record ViewKey(String name, DatabaseType databaseType) {
    static ViewKey of(View view) {
      return new ViewKey(view.getQualifiedName().toLowerCase(Locale.ROOT), view.getDatabaseType());
    }
  }

  /**
   * The views to drop (from the old schema) and to add (from the new one): those that were added,
   * removed or changed, and every view that reads one of them, directly or through other views. A
   * definition with no database type shares its database object with the database-specific ones of
   * the same name, so those are all rebuilt together.
   */
  private Set<ViewKey> viewsToRebuild(Schema oldSchema, Schema newSchema) {
    Map<ViewKey, String> oldSql = indexViewSql(oldSchema);
    Map<ViewKey, String> newSql = indexViewSql(newSchema);
    Set<ViewKey> all = new HashSet<>(oldSql.keySet());
    all.addAll(newSql.keySet());

    Set<ViewKey> rebuild = new HashSet<>();
    for (ViewKey key : all) {
      if (!java.util.Objects.equals(oldSql.get(key), newSql.get(key))) {
        rebuild.add(key);
      }
    }

    int size;
    do {
      size = rebuild.size();
      for (ViewKey changed : List.copyOf(rebuild)) {
        for (ViewKey other : all) {
          boolean sameObject =
              other.name().equals(changed.name())
                  && (other.databaseType() == null || changed.databaseType() == null);
          String sql = newSql.get(other);
          boolean reads =
              sql != null
                  && !other.name().equals(changed.name())
                  && sameDialect(other.databaseType(), changed.databaseType())
                  && mentions(sql, QualifiedName.nameOf(changed.name()));
          if (sameObject || reads) {
            rebuild.add(other);
          }
        }
      }
    } while (rebuild.size() > size);

    return rebuild;
  }

  private List<View> byDepth(List<View> views, Set<ViewKey> selected, boolean ascending) {
    Comparator<View> byDepth =
        Comparator.comparingInt((View view) -> viewDepth(view, views, new HashSet<>()));
    return views.stream()
        .filter(view -> selected.contains(ViewKey.of(view)))
        .sorted(ascending ? byDepth : byDepth.reversed())
        .toList();
  }

  /** The length of the longest chain of views that {@code view} reads. Cycles are cut. */
  private int viewDepth(View view, List<View> views, Set<String> seen) {
    String name = view.getQualifiedName().toLowerCase(Locale.ROOT);
    if (!seen.add(name)) {
      return 0;
    }
    int depth = 0;
    for (View other : views) {
      if (!other.getQualifiedName().equalsIgnoreCase(name)
          && sameDialect(view.getDatabaseType(), other.getDatabaseType())
          && mentions(view.getSql(), other.getName())) {
        depth = Math.max(depth, 1 + viewDepth(other, views, seen));
      }
    }
    seen.remove(name);
    return depth;
  }

  private static boolean sameDialect(DatabaseType a, DatabaseType b) {
    return a == null || b == null || a == b;
  }

  /**
   * Whether the SQL mentions the name as a whole identifier. A match in a comment or a string only
   * costs a harmless extra drop and re-create.
   */
  private static boolean mentions(String sql, String name) {
    return Pattern.compile(
            "(?<![\\p{L}\\p{N}_])" + Pattern.quote(name) + "(?![\\p{L}\\p{N}_])",
            Pattern.CASE_INSENSITIVE)
        .matcher(sql)
        .find();
  }

  private Map<ViewKey, String> indexViewSql(Schema schema) {
    Map<ViewKey, String> map = new HashMap<>();
    for (View view : schema.getViews()) {
      map.put(ViewKey.of(view), view.getSql());
    }
    return map;
  }

  private void dropFunctions(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Function> newByKey = indexFunctionsByKey(newSchema);
    for (Function old : oldSchema.getFunctions()) {
      Function nw = newByKey.get(functionKey(old));
      if (nw == null || !java.util.Objects.equals(old.getSql(), nw.getSql())) {
        changeSet.addChange(
            new DropFunctionChange(
                QualifiedName.of(old.getSchemaName(), old.getName()), old.getDatabaseType()));
      }
    }
  }

  private void addFunctions(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Function> oldByKey = indexFunctionsByKey(oldSchema);
    for (Function nw : newSchema.getFunctions()) {
      Function old = oldByKey.get(functionKey(nw));
      if (old == null) {
        changeSet.addChange(new AddFunctionChange(nw));
      } else if (!java.util.Objects.equals(old.getSql(), nw.getSql())) {
        changeSet.addChange(new AddFunctionChange(nw));
      }
    }
  }

  private void dropProcedures(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Procedure> newByKey = indexProceduresByKey(newSchema);
    for (Procedure old : oldSchema.getProcedures()) {
      Procedure nw = newByKey.get(procedureKey(old));
      if (nw == null || !java.util.Objects.equals(old.getSql(), nw.getSql())) {
        changeSet.addChange(
            new DropProcedureChange(
                QualifiedName.of(old.getSchemaName(), old.getName()), old.getDatabaseType()));
      }
    }
  }

  private void addProcedures(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Procedure> oldByKey = indexProceduresByKey(oldSchema);
    for (Procedure nw : newSchema.getProcedures()) {
      Procedure old = oldByKey.get(procedureKey(nw));
      if (old == null) {
        changeSet.addChange(new AddProcedureChange(nw));
      } else if (!java.util.Objects.equals(old.getSql(), nw.getSql())) {
        changeSet.addChange(new AddProcedureChange(nw));
      }
    }
  }

  private void addEnumTypes(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, EnumType> oldByName = indexEnumTypesByName(oldSchema);
    for (EnumType nw : newSchema.getEnumTypes()) {
      EnumType old = oldByName.get(nw.getName().toLowerCase());
      if (old == null) {
        changeSet.addChange(new AddEnumTypeChange(nw));
      } else if (!enumTypesEqual(old, nw)) {
        changeSet.addChange(new ModifyEnumTypeChange(old, nw));
      }
    }
  }

  private void dropEnumTypes(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, EnumType> newByName = indexEnumTypesByName(newSchema);
    for (EnumType old : oldSchema.getEnumTypes()) {
      if (!newByName.containsKey(old.getName().toLowerCase())) {
        changeSet.addChange(new DropEnumTypeChange(old.getName()));
      }
    }
  }

  private Map<String, EnumType> indexEnumTypesByName(Schema schema) {
    Map<String, EnumType> map = new HashMap<>();
    for (EnumType enumType : schema.getEnumTypes()) {
      map.put(enumType.getName().toLowerCase(), enumType);
    }
    return map;
  }

  private boolean enumTypesEqual(EnumType a, EnumType b) {
    List<EnumValue> av = a.getValues();
    List<EnumValue> bv = b.getValues();
    if (av.size() != bv.size()) {
      return false;
    }
    for (int i = 0; i < av.size(); i++) {
      if (!java.util.Objects.equals(av.get(i).getName(), bv.get(i).getName())
          || !java.util.Objects.equals(av.get(i).getCode(), bv.get(i).getCode())) {
        return false;
      }
    }
    return true;
  }

  private void addOtherSql(
      ChangeSet changeSet, Schema oldSchema, Schema newSchema, OtherSqlOrder order) {
    for (OtherSql nw : newSchema.getOtherSql()) {
      // Blank entries generate nothing on a fresh install, so a migration must not emit them
      // either.
      if (nw.getOrder() == order
          && !trimmed(nw.getSql()).isEmpty()
          && !containsOtherSql(oldSchema.getOtherSql(), nw)) {
        changeSet.addChange(new AddOtherSqlChange(nw));
      }
    }
  }

  private void dropOtherSql(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    for (OtherSql old : oldSchema.getOtherSql()) {
      if (!trimmed(old.getSql()).isEmpty() && !containsOtherSql(newSchema.getOtherSql(), old)) {
        changeSet.addChange(new DropOtherSqlChange(old));
      }
    }
  }

  private boolean containsOtherSql(List<OtherSql> entries, OtherSql target) {
    return entries.stream()
        .anyMatch(
            o ->
                o.getDatabaseType() == target.getDatabaseType()
                    && o.getOrder() == target.getOrder()
                    && trimmed(o.getSql()).equals(trimmed(target.getSql())));
  }

  // Triggers are always a separate generation pass, even for a brand-new table, so a new table's
  // triggers are diffed against an empty list instead of skipping the table.
  private void addTriggers(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Table> oldTablesByName = indexTablesByName(oldSchema);
    for (Table newTable : newSchema.getTables()) {
      Table oldTable = oldTablesByName.get(newTable.getQualifiedName());
      List<Trigger> oldTriggers = oldTable == null ? List.of() : oldTable.getTriggers();
      for (Trigger trigger : newTable.getTriggers()) {
        if (!containsTrigger(oldTriggers, trigger)) {
          changeSet.addChange(new AddTriggerChange(newTable.getQualifiedName(), trigger));
        }
      }
    }
  }

  private void dropTriggers(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Table> newTablesByName = indexTablesByName(newSchema);
    for (Table oldTable : oldSchema.getTables()) {
      Table newTable = newTablesByName.get(oldTable.getQualifiedName());
      if (newTable == null) {
        continue;
      }
      for (Trigger trigger : oldTable.getTriggers()) {
        if (!containsTrigger(newTable.getTriggers(), trigger)) {
          changeSet.addChange(new DropTriggerChange(oldTable.getQualifiedName(), trigger));
        }
      }
    }
  }

  private boolean containsTrigger(List<Trigger> triggers, Trigger target) {
    return triggers.stream()
        .anyMatch(
            t ->
                t.getTriggerType() == target.getTriggerType()
                    && t.getDatabaseType() == target.getDatabaseType()
                    && trimmed(t.getTriggerText()).equals(trimmed(target.getTriggerText())));
  }

  // AddTableChange doesn't include initial data, so a new table's is diffed against an empty list.
  private void addInitialData(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Table> oldTablesByName = indexTablesByName(oldSchema);
    for (Table newTable : newSchema.getTables()) {
      Table oldTable = oldTablesByName.get(newTable.getQualifiedName());
      List<InitialData> oldData = oldTable == null ? List.of() : oldTable.getInitialData();
      for (InitialData data : newTable.getInitialData()) {
        if (!containsInitialData(oldData, data)) {
          changeSet.addChange(new AddInitialDataChange(newTable.getQualifiedName(), data));
        }
      }
    }
  }

  private void dropInitialData(ChangeSet changeSet, Schema oldSchema, Schema newSchema) {
    Map<String, Table> newTablesByName = indexTablesByName(newSchema);
    for (Table oldTable : oldSchema.getTables()) {
      Table newTable = newTablesByName.get(oldTable.getQualifiedName());
      if (newTable == null) {
        continue;
      }
      for (InitialData data : oldTable.getInitialData()) {
        if (!containsInitialData(newTable.getInitialData(), data)) {
          changeSet.addChange(new DropInitialDataChange(oldTable.getQualifiedName(), data));
        }
      }
    }
  }

  private boolean containsInitialData(List<InitialData> entries, InitialData target) {
    return entries.stream()
        .anyMatch(
            d ->
                d.getDatabaseType() == target.getDatabaseType()
                    && trimmed(d.getSql()).equals(trimmed(target.getSql())));
  }

  private String trimmed(String s) {
    return s == null ? "" : s.trim();
  }

  private Map<String, Table> indexTablesByName(Schema schema) {
    Map<String, Table> map = new HashMap<>();
    for (Table table : schema.getTables()) {
      map.put(table.getQualifiedName(), table);
    }
    return map;
  }

  private Map<String, Column> indexColumnsByName(Table table) {
    Map<String, Column> map = new HashMap<>();
    for (Column column : table.getColumns()) {
      map.put(column.getName(), column);
    }
    return map;
  }

  private boolean keyExistsIn(Key key, List<Key> keys) {
    for (Key candidate : keys) {
      if (keysEqual(candidate, key)) {
        return true;
      }
    }
    return false;
  }

  private boolean keysEqual(Key a, Key b) {
    if (a.getType() != b.getType()
        || a.isUnique() != b.isUnique()
        || a.isCluster() != b.isCluster()
        || !java.util.Objects.equals(a.getInclude(), b.getInclude())
        || !java.util.Objects.equals(a.getFilter(), b.getFilter())
        || a.getColumns().size() != b.getColumns().size()) {
      return false;
    }

    for (int i = 0; i < a.getColumns().size(); i++) {
      if (!a.getColumns().get(i).getName().equalsIgnoreCase(b.getColumns().get(i).getName())) {
        return false;
      }
    }

    return true;
  }

  private boolean containsConstraint(List<Constraint> constraints, Constraint target) {
    for (Constraint constraint : constraints) {
      if (constraint.getName().equals(target.getName())
          && java.util.Objects.equals(constraint.getDatabaseType(), target.getDatabaseType())
          && java.util.Objects.equals(constraint.getSql(), target.getSql())) {
        return true;
      }
    }
    return false;
  }

  private boolean containsRelation(List<Relation> relations, Relation target) {
    for (Relation relation : relations) {
      if (relation.getFromTableName().equals(target.getFromTableName())
          && relation.getToTableName().equals(target.getToTableName())
          && relation.getType() == target.getType()
          && columnPairsEqual(relation.getColumnPairs(), target.getColumnPairs())) {
        return true;
      }
    }
    return false;
  }

  private boolean columnPairsEqual(List<ColumnPair> a, List<ColumnPair> b) {
    if (a.size() != b.size()) {
      return false;
    }
    for (int i = 0; i < a.size(); i++) {
      ColumnPair pa = a.get(i);
      ColumnPair pb = b.get(i);
      if (!pa.getFromColumnName().equals(pb.getFromColumnName())
          || !pa.getToColumnName().equals(pb.getToColumnName())) {
        return false;
      }
    }
    return true;
  }

  private boolean columnsEqual(Column col1, Column col2) {
    return col1.getType() == col2.getType()
        && col1.getLength() == col2.getLength()
        && col1.getScale() == col2.getScale()
        && col1.isRequired() == col2.isRequired()
        && java.util.Objects.equals(col1.getDefaultConstraint(), col2.getDefaultConstraint())
        && java.util.Objects.equals(col1.getCheckConstraint(), col2.getCheckConstraint())
        && col1.getDatabaseChecks().equals(col2.getDatabaseChecks())
        && java.util.Objects.equals(col1.getEnumType(), col2.getEnumType())
        && col1.getElementType() == col2.getElementType()
        && java.util.Objects.equals(col1.getGenerated(), col2.getGenerated())
        && java.util.Objects.equals(col1.getMinValue(), col2.getMinValue())
        && java.util.Objects.equals(col1.getMaxValue(), col2.getMaxValue());
  }

  private Map<String, Function> indexFunctionsByKey(Schema schema) {
    Map<String, Function> map = new HashMap<>();
    for (Function f : schema.getFunctions()) {
      map.put(functionKey(f), f);
    }
    return map;
  }

  private Map<String, Procedure> indexProceduresByKey(Schema schema) {
    Map<String, Procedure> map = new HashMap<>();
    for (Procedure p : schema.getProcedures()) {
      map.put(procedureKey(p), p);
    }
    return map;
  }

  private String functionKey(Function f) {
    return QualifiedName.of(f.getSchemaName(), f.getName()) + ":" + f.getDatabaseType();
  }

  private String procedureKey(Procedure p) {
    return QualifiedName.of(p.getSchemaName(), p.getName()) + ":" + p.getDatabaseType();
  }
}
