package com.stano.schema.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.stano.schema.model.Schema;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.charset.Charset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("Schema file encodings")
class SchemaEncodingTest {

  @ParameterizedTest
  @CsvSource({"UTF-8", "ISO-8859-1", "UTF-16"})
  @DisplayName("reads a file in the encoding its XML declaration names")
  void readsDeclaredEncoding(String encoding) throws Exception {
    String xml =
        "<?xml version=\"1.0\" encoding=\""
            + encoding
            + "\"?><database xmlns=\"http://stano.com/database\"><view name=\"v\">"
            + "select 'caf\u00e9' as x</view></database>";

    Schema schema =
        new SchemaParser()
            .parseSchema(
                URI.create("file:/schema.xml").toURL(),
                new ByteArrayInputStream(xml.getBytes(Charset.forName(encoding))));

    assertEquals("select 'caf\u00e9' as x", schema.getViews().get(0).getSql().trim());
  }
}
