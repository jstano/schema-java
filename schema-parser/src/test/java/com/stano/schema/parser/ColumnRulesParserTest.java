package com.stano.schema.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.stano.schema.model.Schema;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Column rules the XSD cannot express")
class ColumnRulesParserTest {
  private Schema parse(String body) throws Exception {
    String xml =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<database xmlns=\"http://stano.com/database\">\n"
            + "<enum name=\"Status\"><value name=\"A\" code=\"A\"/></enum>\n"
            + "<table name=\"T\"><columns>"
            + body
            + "</columns></table>\n"
            + "</database>\n";

    return new SchemaParser()
        .parseSchema(
            URI.create("file:///test-schema.xml").toURL(),
            new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
  }

  private List<String> validate(String column) throws Exception {
    return parse(column).validate();
  }

  @Test
  @DisplayName("a valid decimal and a declared enum produce no errors")
  void validColumnsHaveNoErrors() throws Exception {
    assertEquals(
        List.of(),
        validate(
            "<column name=\"D\" type=\"decimal\" length=\"10\" scale=\"10\"/>"
                + "<column name=\"E\" type=\"enum\" enumType=\"Status\"/>"));
  }

  @Test
  @DisplayName("a decimal column with no length is reported")
  void decimalWithoutLengthIsReported() throws Exception {
    List<String> errors = validate("<column name=\"D\" type=\"decimal\"/>");

    assertEquals(1, errors.size(), errors.toString());
    assertTrue(errors.get(0).contains("T.D is a decimal column with no length"), errors.get(0));
  }

  @Test
  @DisplayName("a decimal column whose scale exceeds its length is reported")
  void decimalScaleAboveLengthIsReported() throws Exception {
    List<String> errors =
        validate("<column name=\"D\" type=\"decimal\" length=\"5\" scale=\"6\"/>");

    assertEquals(1, errors.size(), errors.toString());
    assertTrue(errors.get(0).contains("scale 6 greater than its length 5"), errors.get(0));
  }

  @Test
  @DisplayName("an enum column naming an undeclared enum is reported")
  void undeclaredEnumTypeIsReported() throws Exception {
    List<String> errors = validate("<column name=\"E\" type=\"enum\" enumType=\"Nope\"/>");

    assertEquals(1, errors.size(), errors.toString());
    assertTrue(errors.get(0).contains("'Nope', which is not a declared enum"), errors.get(0));
  }

  @Test
  @DisplayName("a second generic check on a column is rejected")
  void duplicateGenericCheckIsRejected() {
    Exception e =
        assertThrows(
            Exception.class,
            () ->
                parse(
                    "<column name=\"Q\" type=\"int\"><check>Q &gt; 0</check>"
                        + "<check>Q &lt; 9</check></column>"));

    assertTrue(e.toString().contains("more than one generic <check>"), e.toString());
  }

  @Test
  @DisplayName("a second check for the same database is rejected by the XSD")
  void duplicateDatabaseCheckIsRejected() {
    Exception e =
        assertThrows(
            Exception.class,
            () ->
                parse(
                    "<column name=\"Q\" type=\"int\">"
                        + "<check databaseType=\"postgresql\">Q &gt; 0</check>"
                        + "<check databaseType=\"postgresql\">Q &lt; 9</check></column>"));

    assertTrue(e.toString().contains("uniqueColumnCheckDatabaseType"), e.toString());
  }

  @Test
  @DisplayName("one generic check plus one check per database is accepted")
  void genericPlusPerDatabaseChecksAreAccepted() throws Exception {
    Schema schema =
        parse(
            "<column name=\"Q\" type=\"int\"><check>Q &gt; 0</check>"
                + "<check databaseType=\"postgresql\">Q &gt; 1</check>"
                + "<check databaseType=\"sqlserver\">Q &gt; 2</check>"
                + "<check databaseType=\"sqlite\">Q &gt; 3</check></column>");

    assertEquals(2, schema.getTable("T").getColumn("Q").getDatabaseChecks().size());
  }

  @Test
  @DisplayName("enumType on a non-enum column and elementType on a non-array column warn")
  void irrelevantTypeAttributesWarn() throws Exception {
    List<String> warnings =
        parse(
                "<column name=\"V\" type=\"varchar\" length=\"5\" enumType=\"Status\"/>"
                    + "<column name=\"I\" type=\"int\" elementType=\"int\"/>")
            .warnings();

    assertEquals(2, warnings.size(), warnings.toString());
    assertTrue(
        warnings.get(0).contains("T.V is a VARCHAR column, so its enumType"), warnings.get(0));
    assertTrue(
        warnings.get(1).contains("T.I is a INT column, so its elementType"), warnings.get(1));
  }

  @Test
  @DisplayName("an enum column with an enumType and an array with an elementType do not warn")
  void relevantTypeAttributesDoNotWarn() throws Exception {
    assertEquals(
        List.of(),
        parse(
                "<column name=\"E\" type=\"enum\" enumType=\"Status\"/>"
                    + "<column name=\"A\" type=\"array\" elementType=\"int\"/>")
            .warnings());
  }
}
