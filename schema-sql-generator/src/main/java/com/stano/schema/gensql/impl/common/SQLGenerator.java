package com.stano.schema.gensql.impl.common;

import com.stano.schema.model.Column;
import com.stano.schema.model.DatabaseType;
import com.stano.schema.model.ForeignKeyMode;
import com.stano.schema.model.Function;
import com.stano.schema.model.Procedure;
import com.stano.schema.model.Schema;
import com.stano.schema.model.Table;
import com.stano.schema.model.View;
import java.io.PrintWriter;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Base class for dialect-specific SQL DDL generators.
 *
 * <p>Each supported database dialect provides a concrete subclass in its own sub-package:
 * PostgreSQL in {@code com.stano.schema.gensql.impl.postgresql}, SQL Server in {@code
 * com.stano.schema.gensql.impl.sqlserver}, and H2 in {@code com.stano.schema.gensql.impl.h2}.
 * Subclasses are obtained via {@link SQLGeneratorFactory} rather than constructed directly.
 *
 * <p>{@link #generate()} drives the overall generation process: it validates the schema, then
 * delegates to the abstract {@code output*} methods (implemented by subclasses) to emit the various
 * kinds of DDL, in an order and selection controlled by the configured {@link OutputMode} and
 * {@link ForeignKeyMode}.
 */
public abstract class SQLGenerator {
  private static final Logger logger = LoggerFactory.getLogger(SQLGenerator.class);

  private final SQLGeneratorOptions sqlGeneratorOptions;

  protected final Schema schema;
  protected final PrintWriter sqlWriter;
  protected final String statementSeparator;
  protected final DatabaseType databaseType;

  /**
   * Creates a new generator, extracting the commonly used fields ({@link #schema}, {@link
   * #sqlWriter}, {@link #statementSeparator}, {@link #databaseType}) from the supplied options.
   *
   * @param sqlGeneratorOptions the options controlling how SQL is generated
   */
  protected SQLGenerator(SQLGeneratorOptions sqlGeneratorOptions) {
    this.sqlGeneratorOptions = sqlGeneratorOptions;
    this.schema = sqlGeneratorOptions.getSchema();
    this.sqlWriter = sqlGeneratorOptions.getSqlWriter();
    this.statementSeparator = sqlGeneratorOptions.getStatementSeparator();
    this.databaseType = sqlGeneratorOptions.getDatabaseType();
  }

  /**
   * Returns the options that this generator was created with.
   *
   * @return the {@link SQLGeneratorOptions} passed to the constructor
   */
  public SQLGeneratorOptions getSqlGeneratorOptions() {
    return sqlGeneratorOptions;
  }

  /**
   * Validates the schema and, if valid, generates the SQL DDL by writing it to the configured
   * writer. If the schema fails validation, the validation errors are logged and nothing is
   * written.
   */
  public void generate() {
    if (logger.isDebugEnabled()) {
      logger.debug(
          String.format("Generating SQL for '%s'", schema.getSchemaURL().toExternalForm()));
    }

    validateSchema();
    outputSQL();
  }

  private void validateSchema() {
    schema.warnings().forEach(logger::warn);

    List<String> errors = schema.validate();

    if (!errors.isEmpty()) {
      errors.forEach(logger::error);
      throw new IllegalArgumentException("the schema is not valid: " + String.join("; ", errors));
    }
  }

  private void outputSQL() {
    String currentLineSeparator = System.setProperty("line.separator", "\n");

    try {
      try {
        outputHeader();

        if (sqlGeneratorOptions.getOutputMode() == OutputMode.INDEXES_ONLY) {
          outputIndexes();
        } else if (sqlGeneratorOptions.getOutputMode() == OutputMode.TRIGGERS_ONLY) {
          outputTriggers();
        } else {
          outputOtherSqlTop();
          outputTables();

          if (sqlGeneratorOptions.getForeignKeyMode() == ForeignKeyMode.RELATIONS) {
            outputRelations();
          }

          outputTriggers();
          outputFunctions();
          outputViews();
          outputProcedures();
          outputOtherSqlBottom();
        }
      } finally {
        sqlWriter.close();
      }
    } finally {
      System.setProperty("line.separator", currentLineSeparator);
    }
  }

  /**
   * Outputs a header at the top of the generated SQL. The default implementation does nothing;
   * subclasses may override it to emit dialect-specific preamble content.
   */
  protected void outputHeader() {}

  /** Outputs the DDL statements that create the tables and their columns. */
  protected abstract void outputTables();

  /**
   * Outputs the DDL statements that establish foreign key relationships between tables. Only
   * invoked when the configured {@link ForeignKeyMode} is {@link ForeignKeyMode#RELATIONS}.
   */
  protected abstract void outputRelations();

  /** Outputs the DDL statements that create indexes. */
  protected abstract void outputIndexes();

  /**
   * Outputs the DDL statements that create triggers, including any triggers used to enforce foreign
   * keys when the configured {@link ForeignKeyMode} is {@link ForeignKeyMode#TRIGGERS}.
   */
  protected abstract void outputTriggers();

  /**
   * Outputs the triggers for a single table (the per-table slice of {@link #outputTriggers()}).
   * Used by migrations, which regenerate a table's whole trigger set when one of its triggers
   * changes. The default implementation throws {@link UnsupportedOperationException}; the concrete
   * generators override it.
   *
   * @param table the table to output triggers for
   */
  public void outputTriggersForTable(Table table) {
    throw new UnsupportedOperationException();
  }

  /**
   * Outputs drops for a table's delete/update triggers that the table no longer needs, so a
   * migration that removes a table's last trigger does not leave the old one behind. The default
   * does nothing; dialects with triggers override it.
   *
   * @param table the table whose obsolete triggers should be dropped
   */
  public void outputDropObsoleteTriggersForTable(Table table) {}

  /** Outputs the DDL statements that create functions. */
  protected abstract void outputFunctions();

  /** Outputs the DDL statements that create views. */
  protected abstract void outputViews();

  /** Outputs the DDL statements that create stored procedures. */
  protected abstract void outputProcedures();

  /** Outputs any other, dialect-specific SQL that should appear before the table DDL. */
  protected abstract void outputOtherSqlTop();

  /** Outputs any other, dialect-specific SQL that should appear after all other generated DDL. */
  protected abstract void outputOtherSqlBottom();

  /**
   * Writes the {@code create table} statement for a single table (see {@link
   * TableGenerator#outputCreateTable}), for migrations that add a table. The default implementation
   * throws {@link UnsupportedOperationException}; the concrete generators override it.
   *
   * @param table the table to create
   * @param createClause the text before the opening parenthesis
   * @param tableName the name any follow-up statements should use for the table
   */
  public void outputCreateTable(Table table, String createClause, String tableName) {
    throw new UnsupportedOperationException();
  }

  /**
   * Returns the {@code default} expression a fresh install gives a column (boolean literals for the
   * schema's boolean mode, the dialect's uuid function), or {@code null} if it gets none. The
   * default implementation throws {@link UnsupportedOperationException}; the concrete generators
   * override it.
   *
   * @param table the table the column belongs to
   * @param column the column
   */
  public String getColumnDefaultValue(Table table, Column column) {
    throw new UnsupportedOperationException();
  }

  /**
   * The schema names of everything generated for this database type that lives in a schema: tables,
   * views, functions and procedures. May repeat names.
   */
  protected List<String> getReferencedSchemaNames() {
    DatabaseType databaseType = sqlGeneratorOptions.getDatabaseType();
    return Stream.of(
            schema.getTables().stream().map(Table::getSchemaName),
            schema.getViews(databaseType).stream().map(View::getSchemaName),
            schema.getFunctions().stream()
                .filter(function -> function.getDatabaseType() == databaseType)
                .map(Function::getSchemaName),
            schema.getProcedures().stream()
                .filter(procedure -> procedure.getDatabaseType() == databaseType)
                .map(Procedure::getSchemaName))
        .flatMap(names -> names)
        .filter(Objects::nonNull)
        .toList();
  }

  /**
   * Returns this dialect's {@link ColumnConstraintGenerator}, for callers that need to render a
   * single column's CHECK constraint (e.g. schema-migration-generator's {@code AddColumn} handling)
   * without running a full {@link #generate()} pass, so a migration-generated constraint matches
   * exactly what a fresh install would produce.
   *
   * <p>The default implementation throws {@link UnsupportedOperationException}; the concrete
   * PostgreSQL, H2, and SQL Server generators override it. Test doubles that subclass {@code
   * SQLGenerator} directly for unrelated generator tests are unaffected as long as they don't call
   * this method.
   */
  public ColumnConstraintGenerator getColumnConstraintGenerator() {
    throw new UnsupportedOperationException(
        getClass().getName() + " does not provide a ColumnConstraintGenerator");
  }
}
