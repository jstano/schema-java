package com.stano.schema.installer.schemacontext;

import com.stano.schema.installer.SchemaMigrationException;
import com.stano.schema.migrations.MigrationServices;
import com.stano.schema.model.BooleanMode;
import com.stano.schema.model.ForeignKeyMode;
import java.net.URL;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;
import java.util.Set;

/**
 * Base {@link SchemaContext} implementation backed by a fixed schema {@link URL} and an optional
 * fixed migration script locator.
 *
 * <p>By default, {@link #getBooleanMode()} returns {@link BooleanMode#NATIVE}, {@link
 * #getForeignKeyMode()} returns {@link ForeignKeyMode#RELATIONS}, no post-create script is
 * configured, and a schema is considered already installed when a {@code databaseupgradelog} table
 * exists on the target connection, unless that log shows that the install itself failed (see {@link
 * #schemaIsInstalled(Connection)}). Subclasses such as {@link FileSchemaContext} may override this
 * behavior; {@code FileSchemaContext} in particular always reports the schema as not yet installed.
 */
public class DefaultSchemaContext implements SchemaContext {
  private static final Set<String> SYSTEM_SCHEMAS =
      Set.of("information_schema", "pg_catalog", "sys");

  private final URL schemaUrl;
  private final String migrationScriptLocator;

  protected MigrationServices migrationServices = new MigrationServices();

  private boolean indexForeignKeys;

  /**
   * Creates a context for the given schema with no migration script locator configured.
   *
   * @param schemaUrl the location of the schema definition to install
   */
  public DefaultSchemaContext(URL schemaUrl) {
    this(schemaUrl, null);
  }

  /**
   * Creates a context for the given schema and migration script locator.
   *
   * @param schemaUrl the location of the schema definition to install
   * @param migrationScriptLocator the location of migration scripts to run, or {@code null} if none
   */
  public DefaultSchemaContext(URL schemaUrl, String migrationScriptLocator) {
    this.schemaUrl = schemaUrl;
    this.migrationScriptLocator = migrationScriptLocator;
  }

  /**
   * {@inheritDoc}
   *
   * @return the schema URL passed to the constructor
   */
  @Override
  public URL getSchemaUrl() {
    return schemaUrl;
  }

  /**
   * {@inheritDoc}
   *
   * @param connection unused; the locator is fixed at construction time
   * @return the migration script locator passed to the constructor, or {@code null} if none
   */
  @Override
  public String getMigrationScriptLocator(Connection connection) {
    return migrationScriptLocator;
  }

  /**
   * {@inheritDoc}
   *
   * @param connection unused
   * @return always {@code null}; no post-create script is configured by default
   */
  @Override
  public String getPostCreateScriptLocator(Connection connection) {
    return null;
  }

  /**
   * {@inheritDoc}
   *
   * @return always {@link BooleanMode#NATIVE}
   */
  @Override
  public BooleanMode getBooleanMode() {
    return BooleanMode.NATIVE;
  }

  /**
   * {@inheritDoc}
   *
   * @return always {@link ForeignKeyMode#RELATIONS}
   */
  @Override
  public ForeignKeyMode getForeignKeyMode() {
    return ForeignKeyMode.RELATIONS;
  }

  /**
   * {@inheritDoc}
   *
   * @return {@code false} unless enabled with {@link #setIndexForeignKeys(boolean)}
   */
  @Override
  public boolean isIndexForeignKeys() {
    return indexForeignKeys;
  }

  /**
   * Sets whether installing the schema should also index the referencing columns of each foreign
   * key that no existing key or index already covers.
   *
   * @param indexForeignKeys {@code true} to index foreign keys
   */
  public void setIndexForeignKeys(boolean indexForeignKeys) {
    this.indexForeignKeys = indexForeignKeys;
  }

  /**
   * {@inheritDoc}
   *
   * <p>The installers create {@code databaseupgradelog} before they run the schema SQL, so the
   * table alone doesn't prove the install worked. When every logged install failed, nothing else in
   * the log ever succeeded, and the database holds no tables besides the installer's own
   * bookkeeping, this returns {@code false} so the install is attempted again.
   *
   * @param connection the connection to the target database
   * @return {@code true} if a {@code databaseupgradelog} table exists on the connection and the log
   *     does not show a failed install
   * @throws SQLException if the check cannot be performed
   * @throws SchemaMigrationException if the install did not succeed but tables exist, or it never
   *     finished; installing again could destroy data, so it has to be resolved by hand
   */
  @Override
  public boolean schemaIsInstalled(Connection connection) throws SQLException {
    if (!migrationServices.tableExists(connection, "databaseupgradelog")) {
      return false;
    }

    // Logs written by old installers have no ChangeLogName, so there is nothing to judge by.
    if (!migrationServices.columnExists(connection, "databaseupgradelog", "changelogname")) {
      return true;
    }

    boolean installFailed = false;
    boolean installUnfinished = false;

    try (Statement statement = connection.createStatement();
        ResultSet rs =
            statement.executeQuery(
                "select ChangeLogName, EndDateTime, Error from databaseupgradelog")) {
      while (rs.next()) {
        String changeLogName = rs.getString(1);
        boolean finished = rs.getTimestamp(2) != null;
        boolean failed = rs.getString(3) != null;

        if (finished && !failed) {
          return true;
        }

        if (isInstallScript(changeLogName)) {
          installFailed |= failed;
          installUnfinished |= !finished;
        }
      }
    }

    if (!installFailed && !installUnfinished) {
      return true;
    }

    if (installUnfinished || hasApplicationTables(connection)) {
      throw new SchemaMigrationException(
          new IllegalStateException(
              "The schema install "
                  + (installUnfinished
                      ? "has not finished (it is still running, or was interrupted)"
                      : "failed and left tables behind")
                  + ". See databaseupgradelog. To install again, drop databaseupgradelog and the"
                  + " partially created objects; if the schema was completed by hand, set Error to"
                  + " null and EndDateTime to a value on the install row."));
    }

    return false;
  }

  /** Whether a log entry is for one of the temporary scripts {@code SchemaInstaller} installs. */
  /**
   * Judged from {@code databaseupgradelog}, which records the script under its file name. A script
   * that never started leaves no row and is not reported.
   */
  @Override
  public boolean postCreateScriptFailed(Connection connection) throws SQLException {
    String locator = getPostCreateScriptLocator(connection);
    if (locator == null
        || !migrationServices.tableExists(connection, "databaseupgradelog")
        || !migrationServices.columnExists(connection, "databaseupgradelog", "changelogname")) {
      return false;
    }

    String scriptName = locator.substring(locator.lastIndexOf('/') + 1);
    boolean failed = false;
    boolean unfinished = false;

    try (PreparedStatement statement =
        connection.prepareStatement(
            "select EndDateTime, Error from databaseupgradelog where ChangeLogName = ?")) {
      statement.setString(1, scriptName);
      try (ResultSet rs = statement.executeQuery()) {
        while (rs.next()) {
          boolean finished = rs.getTimestamp(1) != null;
          boolean error = rs.getString(2) != null;
          if (finished && !error) {
            return false;
          }
          failed |= error;
          unfinished |= !finished;
        }
      }
    }

    if (unfinished) {
      throw new SchemaMigrationException(
          new IllegalStateException(
              "The post-create script has not finished (it is still running, or was interrupted)."
                  + " See databaseupgradelog. If it is not running, delete its unfinished row, or"
                  + " set EndDateTime and Error on it to run the script again."));
    }

    return failed;
  }

  private static boolean isInstallScript(String changeLogName) {
    if (changeLogName == null) {
      return false;
    }

    String name = changeLogName.toLowerCase(Locale.ROOT);
    return name.startsWith("_temp_sql_") || name.startsWith("_temp_change_log_");
  }

  private static boolean hasApplicationTables(Connection connection) throws SQLException {
    try (ResultSet rs =
        connection
            .getMetaData()
            .getTables(
                connection.getCatalog(), null, "%", new String[] {"TABLE", "PARTITIONED TABLE"})) {
      while (rs.next()) {
        String schemaName = rs.getString("TABLE_SCHEM");
        if (schemaName != null && SYSTEM_SCHEMAS.contains(schemaName.toLowerCase(Locale.ROOT))) {
          continue;
        }

        String name = rs.getString("TABLE_NAME").toLowerCase(Locale.ROOT);
        if (!name.startsWith("databaseupgradelog")
            && !name.startsWith("databasechangelog")
            && !name.startsWith("flyway_schema_history")) {
          return true;
        }
      }
    }

    return false;
  }

  /**
   * {@inheritDoc}
   *
   * <p>This implementation does nothing.
   *
   * @param connection the connection to the target database
   * @throws SQLException never thrown by this implementation
   */
  @Override
  public void schemaInstalled(Connection connection) throws SQLException {}
}
