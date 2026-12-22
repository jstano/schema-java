package com.stano.schema.gensql.impl.sqlserver;

import com.stano.schema.gensql.impl.common.ProcedureGenerator;
import com.stano.schema.gensql.impl.common.SQLGenerator;
import com.stano.schema.model.Procedure;

class SQLServerProcedureGenerator extends ProcedureGenerator {

  SQLServerProcedureGenerator(SQLGenerator sqlGenerator) {

    super(sqlGenerator);
  }

  @Override
  protected void outputProcedure(Procedure procedure) {

    String schemaName = procedure.getSchemaName();
    if (schemaName == null || schemaName.equalsIgnoreCase("public")) {
      schemaName = "dbo";
    }

    sqlWriter.println(
        "drop procedure if exists " + schemaName + "." + procedure.getName() + statementSeparator);
    sqlWriter.println(procedure.getSql() + statementSeparator);
    sqlWriter.println();
  }
}
