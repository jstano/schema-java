package com.stano.schema.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@DisplayName("Flyway script configuration for generated migrations")
class FlywayScriptConfigTest {

  @TempDir Path directory;

  @Test
  @DisplayName("turns placeholder replacement off only for a script containing ${")
  void writesConfigOnlyWhenNeeded() throws Exception {
    Path plain = Files.writeString(directory.resolve("V1__a.sql"), "select 1;");
    Path literal = Files.writeString(directory.resolve("V2__b.sql"), "select '${name}';");

    GitSchemaDiffCli.writeFlywayScriptConfig(plain);
    GitSchemaDiffCli.writeFlywayScriptConfig(literal);

    assertFalse(Files.exists(directory.resolve("V1__a.sql.conf")));
    assertEquals(
        "placeholderReplacement=false\n", Files.readString(directory.resolve("V2__b.sql.conf")));
  }
}
