import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.output.OutputUnit;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class BowtieJsonSchemaValidatorTest {

  private static final ObjectMapper MAPPER = JsonMapper.builder().build();

  @Test
  void appendKeywordLocationHandlesRootAndId() {
    assertEquals("#/title",
                 BowtieJsonSchemaValidator.appendKeywordLocation("#", "title"));
    assertEquals("#/title",
                 BowtieJsonSchemaValidator.appendKeywordLocation("", "title"));
    assertEquals("#/title",
                 BowtieJsonSchemaValidator.appendKeywordLocation(null, "title"));
    assertEquals("https://example.com/schema#/title",
                 BowtieJsonSchemaValidator.appendKeywordLocation(
                     "https://example.com/schema", "title"));
    assertEquals("https://example.com/schema#/title",
                 BowtieJsonSchemaValidator.appendKeywordLocation(
                     "https://example.com/schema#", "title"));
  }

  @Test
  void appendKeywordLocationHandlesEmptyPropertyAndKeywordNamedTitle() {
    assertEquals("#/properties/title/title",
                 BowtieJsonSchemaValidator.appendKeywordLocation(
                     "#/properties/title", "title"));
    assertEquals("#/properties//title",
                 BowtieJsonSchemaValidator.appendKeywordLocation(
                     "#/properties/", "title"));
    assertEquals("#//title",
                 BowtieJsonSchemaValidator.appendKeywordLocation("#/", "title"));
  }

  @Test
  void appendKeywordLocationEscapesAndPercentEncodesTokens() {
    assertEquals("#/properties/a%2541/title",
                 BowtieJsonSchemaValidator.appendKeywordLocation(
                     "#/properties/a%41", "title"));
    assertEquals("#/patternProperties/%5Ea/title",
                 BowtieJsonSchemaValidator.appendKeywordLocation(
                     "#/patternProperties/^a", "title"));
    assertEquals("#/properties/foo%20bar/title",
                 BowtieJsonSchemaValidator.appendKeywordLocation(
                     "#/properties/foo bar", "title"));
    assertEquals("#/properties/a~0b~1c/title",
                 BowtieJsonSchemaValidator.appendKeywordLocation(
                     "#/properties/a~0b~1c", "title"));
    assertEquals("#/x-a~1b~0c%25d",
                 BowtieJsonSchemaValidator.appendKeywordLocation(
                     "#", "x-a/b~c%d"));
    assertThrows(IllegalArgumentException.class,
                 () -> BowtieJsonSchemaValidator.appendKeywordLocation(
                     "https://example.com/schema#anchor", "title"));
  }

  @Test
  void extractAnnotationsMapsRelativeAbsoluteAndDetails() {
    OutputUnit root = new OutputUnit();
    root.setValid(true);
    root.setSchemaLocation("#");
    root.setInstanceLocation(null);
    root.setAnnotations(new LinkedHashMap<>(Map.of("title", "Root")));

    OutputUnit child = new OutputUnit();
    child.setValid(true);
    child.setSchemaLocation("https://example.com/sub#/properties/");
    child.setInstanceLocation("/");
    child.setAnnotations(new LinkedHashMap<>(Map.of("title", "EmptyKey")));

    root.setDetails(List.of(child));

    List<Map<String, Object>> collected = new ArrayList<>();
    BowtieJsonSchemaValidator.extractAnnotations(root, collected);

    assertEquals(2, collected.size());

    Map<String, Object> first = collected.get(0);
    assertEquals("title", first.get("keyword"));
    assertEquals("", first.get("instanceLocation"));
    assertEquals("#/title", first.get("keywordLocation"));
    assertNull(first.get("absoluteKeywordLocation"));
    assertEquals("Root", first.get("annotation"));

    Map<String, Object> second = collected.get(1);
    assertEquals("title", second.get("keyword"));
    assertEquals("/", second.get("instanceLocation"));
    assertNull(second.get("keywordLocation"));
    assertEquals("https://example.com/sub#/properties//title",
                 second.get("absoluteKeywordLocation"));
    assertEquals("EmptyKey", second.get("annotation"));
  }

  private List<JsonNode> runCommands(List<String> lines) throws Exception {
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    PrintStream out = new PrintStream(baos, true, StandardCharsets.UTF_8);
    BowtieJsonSchemaValidator validator = new BowtieJsonSchemaValidator(out);
    for (String line : lines) {
      validator.handle(line);
    }
    String[] outputLines =
        baos.toString(StandardCharsets.UTF_8).strip().split("\\R");
    List<JsonNode> responses = new ArrayList<>();
    for (String outputLine : outputLines) {
      if (!outputLine.isEmpty()) {
        responses.add(MAPPER.readTree(outputLine));
      }
    }
    return responses;
  }

  @Test
  void endToEndAnnotationsLocationsAndOutputDispatch() throws Exception {
    String start = "{\"cmd\":\"start\",\"version\":1}";
    String dialect =
        "{\"cmd\":\"dialect\",\"dialect\":\"https://json-schema.org/draft/2020-12/schema\"}";

    String runAnnotations = """
        {"cmd":"run","seq":1,"output":"annotations","case":{
          "description":"annotation locations",
          "schema":{
            "title":"Root",
            "properties":{
              "title":{"title":"NestedTitle"},
              "":{"title":"Empty"},
              "a%41":{"title":"Pct"},
              "a~b/c":{"title":"TilSlash"}
            },
            "patternProperties":{
              "^a":{"title":"Caret"}
            }
          },
          "tests":[
            {"description":"t1","instance":{"title":1,"":2,"a%41":3,"a~b/c":4,"apple":5}}
          ]
        }}""".replace('\n', ' ');

    String runIdRoot = """
        {"cmd":"run","seq":2,"output":"annotations","case":{
          "description":"id root",
          "schema":{"$id":"https://example.com/root","title":"IdRoot"},
          "tests":[{"description":"t1","instance":1}]
        }}""".replace('\n', ' ');

    String runFlag = """
        {"cmd":"run","seq":3,"output":"flag","case":{
          "description":"flag",
          "schema":{"type":"string"},
          "tests":[{"description":"t1","instance":"ok"}]
        }}""".replace('\n', ' ');

    String runOmitted = """
        {"cmd":"run","seq":4,"case":{
          "description":"omitted",
          "schema":{"type":"string"},
          "tests":[{"description":"t1","instance":42}]
        }}""".replace('\n', ' ');

    String runUnsupported = """
        {"cmd":"run","seq":5,"output":"verbose","case":{
          "description":"unsupported",
          "schema":{"type":"string"},
          "tests":[{"description":"t1","instance":"ok"}]
        }}""".replace('\n', ' ');

    List<JsonNode> responses = runCommands(List.of(
        start, dialect, runAnnotations, runIdRoot, runFlag, runOmitted,
        runUnsupported));

    assertEquals(7, responses.size());

    JsonNode annResp = responses.get(2);
    assertEquals(1, annResp.get("seq").asInt());
    JsonNode result0 = annResp.get("results").get(0);
    assertTrue(result0.get("valid").asBoolean());
    Set<Map.Entry<String, String>> titleLocations = new LinkedHashSet<>();
    for (JsonNode ann : result0.get("annotations")) {
      if ("title".equals(ann.get("keyword").asString())) {
        titleLocations.add(Map.entry(ann.get("keywordLocation").asString(),
                                     ann.get("instanceLocation").asString()));
      }
    }
    Set<Map.Entry<String, String>> expectedTitleLocations = Set.of(
        Map.entry("#/title", ""),
        Map.entry("#/properties/title/title", "/title"),
        Map.entry("#/properties//title", "/"),
        Map.entry("#/properties/a%2541/title", "/a%41"),
        Map.entry("#/properties/a~0b~1c/title", "/a~0b~1c"),
        Map.entry("#/patternProperties/%5Ea/title", "/a%41"),
        Map.entry("#/patternProperties/%5Ea/title", "/a~0b~1c"),
        Map.entry("#/patternProperties/%5Ea/title", "/apple"));
    assertEquals(expectedTitleLocations, titleLocations);

    JsonNode idResp = responses.get(3);
    JsonNode idAnns = idResp.get("results").get(0).get("annotations");
    assertEquals(1, idAnns.size());
    assertEquals("https://example.com/root#/title",
                 idAnns.get(0).get("absoluteKeywordLocation").asString());
    assertEquals("", idAnns.get(0).get("instanceLocation").asString());
    assertFalse(idAnns.get(0).has("keywordLocation"));

    JsonNode flagResp = responses.get(4);
    assertTrue(flagResp.get("results").get(0).get("valid").asBoolean());
    assertFalse(flagResp.get("results").get(0).has("annotations"));

    JsonNode omittedResp = responses.get(5);
    assertFalse(omittedResp.get("results").get(0).get("valid").asBoolean());
    assertFalse(omittedResp.get("results").get(0).has("annotations"));

    JsonNode skipResp = responses.get(6);
    assertEquals(5, skipResp.get("seq").asInt());
    assertTrue(skipResp.get("skipped").asBoolean());
    assertTrue(skipResp.get("message").asString().contains("verbose"));
    assertFalse(skipResp.has("issue_url"));
  }
}
