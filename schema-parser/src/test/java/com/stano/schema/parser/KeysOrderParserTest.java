package com.stano.schema.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.stano.schema.model.Schema;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("<keys> child ordering")
class KeysOrderParserTest {
  private static final String PRIMARY = "<primary><column name=\"ID\"/></primary>";
  private static final String UNIQUE = "<unique><column name=\"A\"/></unique>";
  private static final String INDEX = "<index><column name=\"A\"/></index>";

  private Schema parse(String keys) throws Exception {
    String xml =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<database xmlns=\"http://stano.com/database\">\n"
            + "<table name=\"T\">\n"
            + "  <columns>\n"
            + "    <column name=\"ID\" type=\"int\" required=\"true\"/>\n"
            + "    <column name=\"A\" type=\"int\"/>\n"
            + "  </columns>\n"
            + "  <keys>"
            + keys
            + "</keys>\n"
            + "</table>\n"
            + "</database>\n";

    URL url = URI.create("file:///test-schema.xml").toURL();
    InputStream inputStream = new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));

    return new SchemaParser().parseSchema(url, inputStream);
  }

  @Test
  @DisplayName("keys in primary, unique, index order parse")
  void keysInXsdOrderParse() throws Exception {
    Schema schema = parse(PRIMARY + UNIQUE + UNIQUE + INDEX + INDEX);

    assertEquals(3, schema.getTable("T").getKeys().size());
    assertEquals(2, schema.getTable("T").getIndexes().size());
  }

  @Test
  @DisplayName("keys out of order or with a second primary are rejected")
  void keysOutOfOrderAreRejected() {
    for (String keys :
        new String[] {
          PRIMARY + INDEX + UNIQUE, UNIQUE + PRIMARY, INDEX + PRIMARY, PRIMARY + PRIMARY
        }) {
      assertThrows(Exception.class, () -> parse(keys), keys);
    }
  }
}
