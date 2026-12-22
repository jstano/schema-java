package com.stano.schema.gensql.impl.postgresql;

import com.stano.schema.gensql.impl.common.ColumnConstraintGenerator;
import com.stano.schema.gensql.impl.common.FunctionGenerator;
import com.stano.schema.gensql.impl.common.IndexGenerator;
import com.stano.schema.gensql.impl.common.OtherSqlGenerator;
import com.stano.schema.gensql.impl.common.ProcedureGenerator;
import com.stano.schema.gensql.impl.common.RelationGenerator;
import com.stano.schema.gensql.impl.common.SQLGenerator;
import com.stano.schema.gensql.impl.common.SQLGeneratorOptions;
import com.stano.schema.gensql.impl.common.TableGenerator;
import com.stano.schema.gensql.impl.common.TriggerGenerator;
import com.stano.schema.gensql.impl.common.ViewGenerator;
import com.stano.schema.model.Column;
import com.stano.schema.model.EnumType;
import com.stano.schema.model.Table;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

public class PostgreSQLGenerator extends SQLGenerator {

  private final TableGenerator tableGenerator;
  private final RelationGenerator relationGenerator;
  private final IndexGenerator indexGenerator;
  private final FunctionGenerator functionGenerator;
  private final ViewGenerator viewGenerator;
  private final ProcedureGenerator procedureGenerator;
  private final TriggerGenerator triggerGenerator;
  private final OtherSqlGenerator otherSqlGenerator;

  public PostgreSQLGenerator(SQLGeneratorOptions sqlGeneratorOptions) {

    super(sqlGeneratorOptions);

    this.tableGenerator = new PostgreSQLTableGenerator(this);
    this.relationGenerator = new PostgreSQLRelationGenerator(this);
    this.indexGenerator = new PostgreSQLIndexGenerator(this);
    this.functionGenerator = new PostgreSQLFunctionGenerator(this);
    this.viewGenerator = new PostgreSQLViewGenerator(this);
    this.procedureGenerator = new PostgreSQLProcedureGenerator(this);
    this.triggerGenerator = new PostgreSQLTriggerGenerator(this);
    this.otherSqlGenerator = new PostgreSQLOtherSqlGenerator(this);
  }

  @Override
  protected void outputHeader() {

    createSchemas();
    createUUIDFunctions();
    if (getSqlGeneratorOptions().isEmitPostgresExtensions()) {
      createExtensions();
    }
    createEnumTypes();
  }

  private void createSchemas() {

    List<String> schemaNames =
        getReferencedSchemaNames().stream()
            .filter(name -> name != null && !name.equalsIgnoreCase("public"))
            .collect(
                java.util.stream.Collectors.collectingAndThen(
                    java.util.stream.Collectors.toCollection(
                        () -> new TreeSet<>(String.CASE_INSENSITIVE_ORDER)),
                    java.util.ArrayList::new));

    if (schemaNames.isEmpty()) {
      return;
    }

    for (String schemaName : schemaNames) {
      sqlWriter.println("create schema if not exists " + schemaName + statementSeparator);
    }
    sqlWriter.println();
  }

  @Override
  protected void outputTables() {

    tableGenerator.outputTables();
  }

  @Override
  protected void outputRelations() {

    relationGenerator.outputRelations();
  }

  @Override
  protected void outputIndexes() {

    indexGenerator.outputIndexes();
  }

  @Override
  protected void outputTriggers() {

    triggerGenerator.outputTriggers();
  }

  @Override
  public void outputTriggersForTable(Table table) {

    triggerGenerator.outputTriggersForTable(table);
  }

  @Override
  public void outputDropObsoleteTriggersForTable(Table table) {

    triggerGenerator.outputDropObsoleteTriggersForTable(table);
  }

  @Override
  protected void outputFunctions() {

    functionGenerator.outputFunctions();
  }

  @Override
  protected void outputViews() {

    viewGenerator.outputViews();
  }

  @Override
  protected void outputProcedures() {

    procedureGenerator.outputProcedures();
  }

  @Override
  protected void outputOtherSqlTop() {

    otherSqlGenerator.outputOtherSqlTop();
  }

  @Override
  protected void outputOtherSqlBottom() {

    otherSqlGenerator.outputOtherSqlBottom();
  }

  /**
   * Uuid columns default to {@code uuidv7()} on every version. Before PostgreSQL 18 a polyfill
   * built on core {@code gen_random_uuid()} is emitted (no pgcrypto needed); from 18 on the
   * built-in is used. {@code generate_uuid()} is always emitted as a backwards-compatible alias.
   */
  private void createUUIDFunctions() {

    if (getSqlGeneratorOptions().getTargetPostgresVersion() < 18) {
      sqlWriter.println(uuidV7FunctionSql() + statementSeparator);
      sqlWriter.println();
    }
    sqlWriter.println(
        "create or replace function generate_uuid() returns uuid language sql volatile"
            + " parallel safe as $$");
    sqlWriter.println("   select uuidv7();");
    sqlWriter.println("$$" + statementSeparator);
    sqlWriter.println();
  }

  /**
   * The statement, without a separator, that creates the {@code uuidv7()} polyfill for PostgreSQL
   * versions before 18. Migrations use it when they add a table to a database that lacks it.
   */
  public static String uuidV7FunctionSql() {
    return """
    create or replace function uuidv7() returns uuid language sql volatile parallel safe as $$
       -- The low 6 bytes (48 bits) of the UNIX timestamp in milliseconds replace the first 6 bytes of a random
       -- v4 uuid (which already carries the RFC 4122 variant); byte 6 gets the version nibble 0111 (UUID v7)
       select encode(
          set_byte(
             overlay(
                uuid_send(gen_random_uuid())
                placing substring(int8send(floor(extract(epoch from clock_timestamp()) * 1000)::bigint) from 3)
                from 1 for 6
             ),
             6,
             (get_byte(uuid_send(gen_random_uuid()), 6) & 15) | 112
          ),
          'hex'
       )::uuid;
    $$\
    """;
  }

  private void createExtensions() {

    String checkUser = getSqlGeneratorOptions().getExtensionCheckUser();

    sqlWriter.println("do $$");
    sqlWriter.println("begin");
    if (checkUser == null) {
      // Both are "trusted" extensions from PostgreSQL 13, so a database owner can create them;
      // only attempting it tells whether this user can.
      sqlWriter.println("   begin");
      sqlWriter.println("      create extension if not exists \"citext\";");
      sqlWriter.println("      create extension if not exists \"btree_gist\";");
      sqlWriter.println("   exception when insufficient_privilege then");
      outputExtensionNotice();
      sqlWriter.println("   end;");
    } else {
      sqlWriter.println(
          "   if (select usesuper from pg_user where usename = '" + checkUser + "') then");
      sqlWriter.println("      create extension if not exists \"citext\";");
      sqlWriter.println("      create extension if not exists \"btree_gist\";");
      sqlWriter.println("   else");
      outputExtensionNotice();
      sqlWriter.println("   end if;");
    }
    sqlWriter.println("end;");
    sqlWriter.println("$$" + statementSeparator);
    sqlWriter.println();
  }

  private void outputExtensionNotice() {
    sqlWriter.println(
        "      raise notice 'Could not create extensions, user % does not have permission.',"
            + " current_user;");
  }

  private void createEnumTypes() {
    if (schema.getEnumTypes().isEmpty()) {
      return;
    }

    var sortedEnumTypes =
        schema.getEnumTypes().stream()
            .sorted(Comparator.comparing(EnumType::getName, String.CASE_INSENSITIVE_ORDER))
            .toList();

    for (var enumType : sortedEnumTypes) {
      String enumName = enumType.getName().replaceAll("(?<=[a-z0-9])([A-Z])", "_$1").toLowerCase();
      sqlWriter.println("drop type if exists " + enumName + " cascade" + statementSeparator);

      String values =
          enumType.getValues().stream()
              .map(v -> "'" + v.getCode().replace("'", "''") + "'")
              .collect(java.util.stream.Collectors.joining(","));
      sqlWriter.println(
          "create type " + enumName + " as enum (" + values + ")" + statementSeparator);
      sqlWriter.println();
    }
  }

  @Override
  public void outputCreateTable(Table table, String createClause, String tableName) {
    tableGenerator.outputCreateTable(table, createClause, tableName);
  }

  @Override
  public String getColumnDefaultValue(Table table, Column column) {
    return tableGenerator.getColumnDefaultValue(table, column);
  }

  @Override
  public ColumnConstraintGenerator getColumnConstraintGenerator() {
    return new PostgreSQLColumnConstraintGenerator(this);
  }
}
