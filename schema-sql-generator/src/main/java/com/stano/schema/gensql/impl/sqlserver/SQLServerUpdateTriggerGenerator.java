package com.stano.schema.gensql.impl.sqlserver;

import com.stano.schema.gensql.impl.common.SQLGenerator;
import com.stano.schema.model.Aggregation;
import com.stano.schema.model.ColumnPair;
import com.stano.schema.model.Relation;
import com.stano.schema.model.RelationType;
import com.stano.schema.model.Table;
import com.stano.schema.model.TriggerType;
import java.util.List;
import java.util.stream.Collectors;

class SQLServerUpdateTriggerGenerator extends SQLServerBaseTriggerGenerator {

  SQLServerUpdateTriggerGenerator(SQLGenerator sqlGenerator) {

    super(sqlGenerator);
  }

  void outputUpdateTrigger(Table table, List<Relation> relations) {

    String triggerName = table.getName().toLowerCase() + "_update";
    String schemaName =
        table.getSchemaName().equalsIgnoreCase("public") ? "dbo" : table.getSchemaName();
    String fullyQualifiedTrigger = schemaName + "." + triggerName;

    sqlWriter.println(String.format("/* %s */", triggerName));
    sqlWriter.println(
        "if object_id('" + escapeSqlLiteral(fullyQualifiedTrigger) + "', 'TR') is not null");
    sqlWriter.println("   drop trigger " + fullyQualifiedTrigger + statementSeparator);
    sqlWriter.println();

    sqlWriter.println(
        "create trigger "
            + triggerName
            + " on "
            + getFullyQualifiedTableName(table)
            + " for insert,update as");
    sqlWriter.println("BEGIN");

    // output the enforce statements
    for (Relation relation : relations) {
      if (relation.getType() == RelationType.ENFORCE
          || relation.getType() == RelationType.CASCADE
          || relation.getType() == RelationType.SETNULL) {
        outputValidation(relation);
      }
    }

    if (!table.getAggregations().isEmpty()) {
      for (Aggregation aggregation : table.getAggregations()) {
        sqlWriter.println(SQLServerAggregationSql.upsertAggregationSql(table, aggregation));
      }
    }

    outputAdditionalTriggerStatements(table, TriggerType.UPDATE);

    sqlWriter.println("END" + statementSeparator);
    sqlWriter.println();
  }

  /**
   * Rejects the statement if any inserted row has a complete foreign key with no matching parent.
   * Rows with a null in the key are not checked, as with a declared foreign key.
   */
  private void outputValidation(Relation relation) {

    List<ColumnPair> pairs = relation.getColumnPairs();
    String updateClause =
        pairs.stream()
            .map(pair -> "update(" + pair.getFromColumnName() + ")")
            .collect(Collectors.joining(" or "));
    String notNullClause =
        pairs.stream()
            .map(pair -> "i." + pair.getFromColumnName() + " is not null")
            .collect(Collectors.joining(" and "));
    String matchClause =
        pairs.stream()
            .map(pair -> "p." + pair.getToColumnName() + " = i." + pair.getFromColumnName())
            .collect(Collectors.joining(" and "));
    String columnList =
        pairs.stream().map(ColumnPair::getFromColumnName).collect(Collectors.joining(", "));

    sqlWriter.println("   if " + updateClause);
    sqlWriter.println("   begin");
    sqlWriter.println(
        "      if exists (select 1 from Inserted i where "
            + notNullClause
            + " and not exists (select 1 from "
            + getFullyQualifiedTableName(schema.getTable(relation.getToTableName()))
            + " p where "
            + matchClause
            + "))");
    sqlWriter.println("      begin");
    sqlWriter.println("         rollback transaction");
    sqlWriter.println(
        "         raiserror ('The "
            + columnList
            + "''s value doesn''t exist in the "
            + relation.getToTableName()
            + " table.', 16, 1)");
    sqlWriter.println("         return");
    sqlWriter.println("      end");
    sqlWriter.println("   end;");
    sqlWriter.println();
  }
}
