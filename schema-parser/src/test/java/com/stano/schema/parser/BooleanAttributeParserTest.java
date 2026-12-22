package com.stano.schema.parser;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.stano.schema.model.Key;
import com.stano.schema.model.Schema;
import com.stano.schema.model.Table;
import com.stano.schema.model.TableOption;
import java.io.ByteArrayInputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("SchemaParser boolean attributes")
class BooleanAttributeParserTest {

  @ParameterizedTest
  @CsvSource({"true, true", "1, true", "' 1 ', true", "false, false", "0, false"})
  @DisplayName("reads every boolean attribute in each form the XSD allows")
  void readsEveryXsdBooleanForm(String value, boolean expected) throws Exception {
    String xml =
        """
        <database xmlns="http://stano.com/database" caseSensitiveText="%1$s">
          <table name="parent" noExport="%1$s" compress="%1$s" data="%1$s">
            <columns>
              <column name="id" type="int" required="%1$s"/>
              <column name="other" type="int"/>
            </columns>
            <keys>
              <primary cluster="%1$s"><column name="id"/></primary>
              <index unique="%1$s" compress="%1$s"><column name="id"/></index>
            </keys>
            <relations>
              <relation src="id" table="parent" column="id" type="enforce"
                        disableUsageChecking="%1$s"/>
              <compositeRelation table="parent" type="enforce" disableUsageChecking="%1$s">
                <column src="id" name="id"/>
                <column src="other" name="other"/>
              </compositeRelation>
            </relations>
          </table>
        </database>
        """
            .formatted(value);

    Schema schema =
        new SchemaParser()
            .parseSchema(
                new URL("file:/booleans.xml"),
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    Table table = schema.getTable("parent");
    Key primary = table.getPrimaryKey();
    Key index = table.getIndexes().getFirst();

    assertAll(
        () -> assertEquals(expected, schema.isCaseSensitiveText(), "caseSensitiveText"),
        () -> assertEquals(expected, table.isNoExport(), "noExport"),
        () -> assertEquals(expected, table.getOptions().contains(TableOption.NO_EXPORT)),
        () -> assertEquals(expected, table.getOptions().contains(TableOption.COMPRESS)),
        () -> assertEquals(expected, table.getOptions().contains(TableOption.DATA)),
        () -> assertEquals(expected, table.getColumns().getFirst().isRequired(), "required"),
        () -> assertEquals(expected, primary.isCluster(), "cluster"),
        () -> assertEquals(expected, index.isUnique(), "unique"),
        () -> assertEquals(expected, index.isCompress(), "compress"),
        () -> assertEquals(expected, table.getRelations().get(0).isDisableUsageChecking()),
        () -> assertEquals(expected, table.getRelations().get(1).isDisableUsageChecking()));
  }
}
