package com.stano.schema.gensql.impl.sqlserver;

import com.stano.schema.gensql.impl.common.FunctionGenerator;
import com.stano.schema.gensql.impl.common.SQLGenerator;
import com.stano.schema.model.Function;

class SQLServerFunctionGenerator extends FunctionGenerator {

  SQLServerFunctionGenerator(SQLGenerator sqlGenerator) {

    super(sqlGenerator);
  }

  @Override
  protected void outputFunction(Function function) {

    String schemaName = function.getSchemaName();
    if (schemaName == null || schemaName.equalsIgnoreCase("public")) {
      schemaName = "dbo";
    }

    sqlWriter.println(
        "drop function if exists " + schemaName + "." + function.getName() + statementSeparator);
    sqlWriter.println(function.getSql() + statementSeparator);
    sqlWriter.println();
  }
}
