package com.stano.schema.gensql.impl.common;

import com.stano.schema.model.BooleanMode;
import com.stano.schema.model.Column;
import com.stano.schema.model.ColumnType;
import com.stano.schema.model.Naming;
import com.stano.schema.model.Table;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;

public abstract class ColumnGenerator extends BaseGenerator {
  private static final String DF_PREFIX = "df_";

  protected ColumnGenerator(SQLGenerator sqlGenerator) {
    super(sqlGenerator);
  }

  public List<String> getColumnDefinitions(Table table) {
    return table.getColumns().stream()
        .map(column -> getColumnSql(table, column))
        .collect(Collectors.toList());
  }

  protected abstract ColumnTypeGenerator getColumnTypeGenerator();

  protected String getColumnSql(Table table, Column column) {
    // Generated/computed columns take no default in any dialect, so they bypass the options.
    if (column.getGenerated() != null) {
      return String.format(
          "   %s %s%s",
          column.getName(),
          getColumnTypeGenerator().getGeneratedColumnSql(table, column, column.getGenerated()),
          column.isRequired() ? " not null" : "");
    }

    String columnOptions = getColumnOptions(table, column);

    if (StringUtils.isNotBlank(columnOptions)) {
      return String.format(
          "   %s %s %s",
          column.getName(),
          getColumnTypeGenerator().getColumnTypeSql(table, column),
          columnOptions);
    }

    return String.format(
        "   %s %s", column.getName(), getColumnTypeGenerator().getColumnTypeSql(table, column));
  }

  protected String getColumnOptions(Table table, Column column) {
    StringBuilder columnOptions = new StringBuilder();

    if (column.isRequired()) {
      if (columnOptions.length() > 0) {
        columnOptions.append(' ');
      }

      columnOptions.append("not null");
    }

    String defaultValue = getDefaultValue(table, column);

    if (defaultValue != null) {
      if (!columnOptions.isEmpty()) {
        columnOptions.append(' ');
      }

      columnOptions.append(createDefaultConstraint(table, column, defaultValue));
    }

    return columnOptions.toString().trim();
  }

  protected String getDefaultValue(Table table, Column column) {
    String defaultValue = column.getDefaultConstraint();

    if (column.getType() == ColumnType.BOOLEAN) {
      if (defaultValue != null) {
        defaultValue =
            Column.parseBooleanDefault(defaultValue)
                .map(this::convertBooleanDefaultConstraint)
                .orElse(null);
      }
      // No `default` attribute at all means no default constraint — do not silently default
      // a nullable boolean column to `false`.
    } else if (column.getType() == ColumnType.UUID) {
      List<String> primaryKeyColumns = table.getPrimaryKeyColumns();

      if (column.isRequired()
          && primaryKeyColumns != null
          && primaryKeyColumns.size() == 1
          && primaryKeyColumns.contains(column.getName())
          && table.getColumnRelation(column) == null) {
        return getColumnTypeGenerator().getUUIDDefaultValueSql(table.getSchema());
      } else if (defaultValue != null && defaultValue.equalsIgnoreCase("generate_uuid()")) {
        return getColumnTypeGenerator().getUUIDDefaultValueSql(table.getSchema());
      }
    }

    return defaultValue;
  }

  protected String createDefaultConstraint(Table table, Column column, String defaultValue) {
    return String.format(
        "constraint %s default %s",
        defaultConstraintName(table.getName(), column.getName()), defaultValue);
  }

  protected String convertBooleanDefaultConstraint(boolean defaultValue) {
    if (booleanMode == BooleanMode.YES_NO) {
      return defaultValue ? "'Yes'" : "'No'";
    }

    if (booleanMode == BooleanMode.YN) {
      return defaultValue ? "'Y'" : "'N'";
    }

    return defaultValue ? "true" : "false";
  }

  /**
   * Builds the {@code df_<table>_<column>_<hash>} name this generator gives a column's default
   * constraint, so callers outside a full {@code CREATE TABLE} generation (the SQL Server migration
   * generator) can create and drop the exact same constraint.
   */
  public static String defaultConstraintName(String tableName, String columnName) {
    return Naming.hashedColumnName(DF_PREFIX, tableName, columnName);
  }
}
