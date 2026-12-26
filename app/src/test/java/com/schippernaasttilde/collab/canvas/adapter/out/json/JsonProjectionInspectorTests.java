package com.schippernaasttilde.collab.canvas.adapter.out.json;

import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.canvas.config.CanvasProperties;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class JsonProjectionInspectorTests {

  private static final int LIMIT = 300_000;

  private final DocumentId id = new DocumentId(UUID.randomUUID());
  private final JsonProjectionInspector inspector =
      new JsonProjectionInspector(
          JsonMapper.shared(),
          new CanvasProperties(
              "http://localhost", "", 1, 1, LIMIT, 1, Set.of(1), false, null, null, null));

  @Test
  void readsNamesAndTexts() {
    var found = inspector.inspect(id, projection(layer("Title", "0", "Hello")).getBytes()).get();
    assertThat(found.schemaVersion()).isEqualTo(1);
    assertThat(found.plainText()).isEqualTo("Page 1\nTitle\nHello\n");
    assertThat(inspector.plainText(found.json())).isEqualTo(found.plainText());
  }

  @Test
  void replacesWhatPostgresRefuses() {
    var json = projection(layer("a\\u0000b", "0", "\\ud800 😀"));
    var found = inspector.inspect(id, json.getBytes(StandardCharsets.UTF_8)).get();
    assertThat(found.plainText()).isEqualTo("Page 1\na\uFFFDb\n\uFFFD 😀\n");
    assertThat(found.json()).doesNotContain("\\u0000").doesNotContainIgnoringCase("\\ud800");
  }

  @Test
  void keepsThePlainTextSmall() {
    var json =
        projection(layer("a", "0", "é".repeat(40_000)) + "," + layer("b", "0", "é".repeat(40_000)));
    var text = inspector.inspect(id, json.getBytes(StandardCharsets.UTF_8)).get().plainText();
    assertThat(text.getBytes(StandardCharsets.UTF_8)).hasSizeBetween(80_000, 102_400);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "null",
        "[]",
        "{",
        "{\"documentId\": \"%s\", \"schemaVersion\": 2, \"pages\": []}",
        "{\"documentId\": \"%s\", \"schemaVersion\": 1}",
        "{\"documentId\": \"%s\", \"schemaVersion\": 1, \"pages\": [], \"more\": 1}",
        "{\"documentId\": \"another\", \"schemaVersion\": 1, \"pages\": []}"
      })
  void refusesWhatIsNotAProjectionOfThisDocument(String json) {
    assertThat(inspector.inspect(id, json.formatted(id.value()).getBytes())).isEmpty();
  }

  @Test
  void refusesHugeNumbersAndFiles() {
    assertThat(inspector.inspect(id, projection(layer("a", "1e999", "b")).getBytes())).isEmpty();
    var large = projection(layer("a", "0", "b".repeat(LIMIT)));
    assertThat(inspector.inspect(id, large.getBytes())).isEmpty();
    assertThat(inspector.inspect(id, null)).isEmpty();
  }

  private String projection(String layers) {
    return """
    {"documentId": "%s", "schemaVersion": 1,
     "pages": [{"id": "p", "name": "Page 1", "layers": [%s]}]}
    """
        .formatted(id.value(), layers);
  }

  private static String layer(String name, String x, String text) {
    return """
    {"id": "l", "type": "text", "name": "%s", "parentId": null,
     "bounds": [%s, 0, 1, 1], "text": ["%s"]}
    """
        .formatted(name, x, text);
  }
}
