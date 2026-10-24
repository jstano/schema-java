package com.stano.schema.parser.xmlparser;

import com.stano.schema.model.DatabaseType;
import com.stano.schema.model.Procedure;
import com.stano.schema.model.Schema;
import java.util.ArrayList;
import java.util.List;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;

public class ProcedureContentHandler extends AbstractContentHandler {
  private String name;
  private DatabaseType databaseType;
  private boolean skip;
  private List<VendorSql> vendorSqlList = new ArrayList<>();

  public ProcedureContentHandler(SchemaContentHandler schemaContentHandler, Schema schema) {
    super(schemaContentHandler, schema);
  }

  @Override
  public void startElement(String namespaceURI, String localName, String qName, Attributes atts)
      throws SAXException {
    switch (localName) {
      case "procedure" -> {
        name = atts.getValue("name");
        vendorSqlList.clear();
      }
      case "sql" -> {
        skip = isOtherEngine(atts.getValue("databaseType"));
        databaseType =
            skip ? null : DatabaseType.fromString(atts.getValue("databaseType").toUpperCase());
        initContentStorage();
      }
    }
  }

  @Override
  public void endElement(String namespaceURI, String localName, String qName) throws SAXException {
    switch (localName) {
      case "procedure" ->
          vendorSqlList.forEach(
              vendorSql -> {
                schema.addProcedure(
                    new Procedure(
                        getCurrentSchemaName(),
                        name,
                        vendorSql.getDatabaseType(),
                        vendorSql.getSql()));
              });
      case "sql" -> {
        if (!skip) {
          vendorSqlList.add(new VendorSql(databaseType, getContent()));
        }
      }
    }
  }
}
