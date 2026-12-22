package com.stano.schema.genmigration;

import com.stano.schema.diff.ChangeSet;
import com.stano.schema.diff.SchemaDiffEngine;
import com.stano.schema.genmigration.impl.common.MigrationGenerator;
import com.stano.schema.genmigration.impl.common.MigrationGeneratorFactory;
import com.stano.schema.genmigration.impl.common.MigrationGeneratorOptions;
import com.stano.schema.model.DatabaseType;
import com.stano.schema.model.Schema;
import java.io.PrintWriter;

/**
 * Entry point for turning schema changes into dialect-specific migration SQL.
 *
 * <p>{@code GenMigration} either accepts a {@link ChangeSet} directly, or derives one from two
 * {@link Schema} instances via {@link SchemaDiffEngine}, then delegates SQL generation to the
 * {@link MigrationGenerator} produced by {@link MigrationGeneratorFactory} for the requested {@link
 * DatabaseType}, writing the resulting statements to the supplied {@link PrintWriter}.
 */
public class GenMigration {
  public MigrationGeneratorFactory migrationGeneratorFactory = new MigrationGeneratorFactory();

  /**
   * Diffs two schema versions and writes the migration SQL needed to evolve {@code oldSchema} into
   * {@code newSchema}, using the target database's default statement separator.
   *
   * @param oldSchema the starting schema version
   * @param newSchema the target schema version
   * @param databaseType the target database dialect
   * @param writer the destination for the generated SQL statements
   */
  public void generateMigrationSQL(
      Schema oldSchema, Schema newSchema, DatabaseType databaseType, PrintWriter writer) {
    generateMigrationSQL(oldSchema, newSchema, databaseType, writer, false);
  }

  /**
   * Diffs two schema versions and writes the migration SQL needed to evolve {@code oldSchema} into
   * {@code newSchema}, optionally treating the foreign key indexes of {@code GenSQL
   * --index-foreign-keys} as part of both schemas.
   *
   * <p>When {@code indexForeignKeys} is set, {@link Schema#addForeignKeyIndexes()} is applied to
   * <em>both</em> schemas (mutating them) before diffing, so the diff treats those indexes as
   * ordinary ones; applying it to only one side would add or drop every one of them.
   *
   * @param oldSchema the starting schema version
   * @param newSchema the target schema version
   * @param databaseType the target database dialect
   * @param writer the destination for the generated SQL statements
   * @param indexForeignKeys whether to index foreign keys in both schemas before diffing
   */
  public void generateMigrationSQL(
      Schema oldSchema,
      Schema newSchema,
      DatabaseType databaseType,
      PrintWriter writer,
      boolean indexForeignKeys) {
    if (indexForeignKeys) {
      oldSchema.addForeignKeyIndexes();
      newSchema.addForeignKeyIndexes();
    }

    SchemaDiffEngine engine = new SchemaDiffEngine();
    ChangeSet changeSet = engine.diff(oldSchema, newSchema);
    generateMigrationSQL(databaseType, changeSet, newSchema, writer);
  }

  /**
   * Generates migration SQL for an existing {@link ChangeSet}, using the target schema for the
   * context a change alone doesn't carry: enum column sizing, check constraints (including {@code
   * minValue}/{@code maxValue} bounds and enum value lists), trigger regeneration, and views.
   *
   * @param databaseType the target database dialect
   * @param changeSet the set of schema changes to generate SQL for
   * @param newSchema the schema the changes evolve to
   * @param writer the destination for the generated SQL statements
   */
  public void generateMigrationSQL(
      DatabaseType databaseType, ChangeSet changeSet, Schema newSchema, PrintWriter writer) {
    MigrationGeneratorOptions options =
        new MigrationGeneratorOptions(changeSet, writer, databaseType, newSchema);
    migrationGeneratorFactory.createGenerator(options).generate();
  }

  /**
   * Same as {@link #generateMigrationSQL(DatabaseType, ChangeSet, Schema, PrintWriter)}, with an
   * explicit statement separator.
   *
   * @param databaseType the target database dialect
   * @param changeSet the set of schema changes to generate SQL for
   * @param newSchema the schema the changes evolve to
   * @param writer the destination for the generated SQL statements
   * @param statementSeparator the separator appended after each generated SQL statement
   */
  public void generateMigrationSQL(
      DatabaseType databaseType,
      ChangeSet changeSet,
      Schema newSchema,
      PrintWriter writer,
      String statementSeparator) {
    MigrationGeneratorOptions options =
        new MigrationGeneratorOptions(
            changeSet, writer, databaseType, statementSeparator, newSchema);
    migrationGeneratorFactory.createGenerator(options).generate();
  }

  /**
   * Generates migration SQL for an existing {@link ChangeSet}, using an explicit statement
   * separator.
   *
   * <p>No {@link Schema} is supplied, so enum columns are typed {@code varchar(255)} and column
   * check constraints are omitted. Prefer {@link #generateMigrationSQL(DatabaseType, ChangeSet,
   * Schema, PrintWriter, String)}.
   *
   * @param databaseType the target database dialect
   * @param changeSet the set of schema changes to generate SQL for
   * @param writer the destination for the generated SQL statements
   * @param statementSeparator the separator appended after each generated SQL statement
   */
  public void generateMigrationSQL(
      DatabaseType databaseType,
      ChangeSet changeSet,
      PrintWriter writer,
      String statementSeparator) {
    MigrationGeneratorOptions options =
        new MigrationGeneratorOptions(changeSet, writer, databaseType, statementSeparator);
    MigrationGenerator generator = migrationGeneratorFactory.createGenerator(options);
    generator.generate();
  }

  /**
   * Generates migration SQL for an existing {@link ChangeSet}, using the target database's default
   * statement separator.
   *
   * <p>No {@link Schema} is supplied, so enum columns are typed {@code varchar(255)} and column
   * check constraints are omitted. Prefer {@link #generateMigrationSQL(DatabaseType, ChangeSet,
   * Schema, PrintWriter)}.
   *
   * @param databaseType the target database dialect
   * @param changeSet the set of schema changes to generate SQL for
   * @param writer the destination for the generated SQL statements
   */
  public void generateMigrationSQL(
      DatabaseType databaseType, ChangeSet changeSet, PrintWriter writer) {
    MigrationGeneratorOptions options =
        new MigrationGeneratorOptions(changeSet, writer, databaseType);
    MigrationGenerator generator = migrationGeneratorFactory.createGenerator(options);
    generator.generate();
  }
}
