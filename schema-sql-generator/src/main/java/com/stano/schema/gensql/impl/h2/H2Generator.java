package com.stano.schema.gensql.impl.h2;

import com.stano.schema.gensql.impl.common.ColumnConstraintGenerator;
import com.stano.schema.gensql.impl.common.IndexGenerator;
import com.stano.schema.gensql.impl.common.RelationGenerator;
import com.stano.schema.gensql.impl.common.SQLGenerator;
import com.stano.schema.gensql.impl.common.SQLGeneratorOptions;
import com.stano.schema.gensql.impl.common.TableGenerator;
import com.stano.schema.gensql.impl.common.ViewGenerator;
import com.stano.schema.model.Column;
import com.stano.schema.model.Table;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Collectors;

public class H2Generator extends SQLGenerator {

  private final TableGenerator tableGenerator;
  private final RelationGenerator relationGenerator;
  private final IndexGenerator indexGenerator;
  private final ViewGenerator viewGenerator;

  public H2Generator(SQLGeneratorOptions sqlGeneratorOptions) {

    super(sqlGeneratorOptions);

    this.tableGenerator = new H2TableGenerator(this);
    this.relationGenerator = new H2RelationGenerator(this);
    this.indexGenerator = new H2IndexGenerator(this);
    this.viewGenerator = new H2ViewGenerator(this);
  }

  @Override
  protected void outputHeader() {

    List<String> schemaNames =
        getReferencedSchemaNames().stream()
            .filter(name -> name != null && !name.equalsIgnoreCase("public"))
            .collect(Collectors.toCollection(() -> new TreeSet<>(String.CASE_INSENSITIVE_ORDER)))
            .stream()
            .toList();

    for (String schemaName : schemaNames) {
      sqlWriter.println("create schema if not exists " + schemaName + statementSeparator);
    }
    if (!schemaNames.isEmpty()) {
      sqlWriter.println();
    }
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
  protected void outputOtherSqlTop() {}

  @Override
  protected void outputOtherSqlBottom() {}

  @Override
  protected void outputTriggers() {}

  @Override
  public void outputTriggersForTable(Table table) {}

  @Override
  protected void outputFunctions() {}

  @Override
  protected void outputViews() {

    viewGenerator.outputViews();
  }

  @Override
  protected void outputProcedures() {}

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
    return new H2ColumnConstraintGenerator(this);
  }
}
