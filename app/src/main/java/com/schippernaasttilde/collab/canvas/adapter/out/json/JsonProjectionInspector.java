package com.schippernaasttilde.collab.canvas.adapter.out.json;

import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SchemaRegistryConfig;
import com.networknt.schema.SpecificationVersion;
import com.schippernaasttilde.collab.canvas.application.port.out.ProjectionInspector;
import com.schippernaasttilde.collab.canvas.config.CanvasProperties;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

@Component
@Profile("app")
class JsonProjectionInspector implements ProjectionInspector {

  /** Keeps an event on Kafka and an entry in the search index small. */
  private static final int MAX_TEXT_BYTES = 100 * 1024;

  private final JsonMapper json;
  private final int maxBytes;
  private final Map<Integer, Schema> schemas = new HashMap<>();

  JsonProjectionInspector(JsonMapper json, CanvasProperties properties) {
    this.json = json;
    this.maxBytes = properties.projectionLimitBytes();
    var registry =
        SchemaRegistry.withDefaultDialect(
            SpecificationVersion.DRAFT_2020_12,
            it -> it.schemaRegistryConfig(SchemaRegistryConfig.builder().failFast(true).build()));
    for (var version : properties.supportedSchemaVersions()) {
      var file = "/canvas-projection/v" + version + ".json";
      try (var schema = getClass().getResourceAsStream(file)) {
        schemas.put(version, registry.getSchema(Objects.requireNonNull(schema, file)));
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
  }

  @Override
  public Optional<Inspected> inspect(DocumentId documentId, byte[] projection) {
    if (projection == null || projection.length > maxBytes) {
      return Optional.empty();
    }
    try {
      var root = json.readTree(projection);
      var version = root.path("schemaVersion").asInt(0);
      var schema = schemas.get(version);
      if (schema == null
          || !schema.validate(root).isEmpty()
          || !documentId.value().toString().equals(root.path("documentId").asString())) {
        return Optional.empty();
      }
      var storable = storable(root);
      return Optional.of(new Inspected(json.writeValueAsString(storable), version, text(storable)));
    } catch (JacksonException e) {
      return Optional.empty();
    }
  }

  @Override
  public String plainText(String storedProjection) {
    return text(json.readTree(storedProjection));
  }

  /** PostgreSQL refuses the NUL character and halves of surrogate pairs in jsonb. */
  private JsonNode storable(JsonNode node) {
    if (node.isDouble() && !Double.isFinite(node.doubleValue())) {
      throw new JacksonException("Too large a number") {}; // such as 1e999
    }
    if (node.isString()) {
      return json.getNodeFactory().stringNode(storable(node.stringValue()));
    }
    if (node instanceof ArrayNode array) {
      for (int i = 0; i < array.size(); i++) {
        array.set(i, storable(array.get(i)));
      }
    } else if (node instanceof ObjectNode object) {
      for (var name : List.copyOf(object.propertyNames())) {
        object.set(name, storable(object.get(name)));
      }
    }
    return node;
  }

  private static String storable(String text) {
    var clean = new StringBuilder(text.length());
    text.codePoints()
        .forEach(it ->
            clean.appendCodePoint(
                it == 0 || Character.getType(it) == Character.SURROGATE ? '\uFFFD' : it));
    return clean.toString();
  }

  private static String text(JsonNode root) {
    var text = new StringBuilder();
    var room = MAX_TEXT_BYTES;
    var parts = new ArrayList<String>();
    for (var page : root.path("pages")) {
      parts.add(page.path("name").asString());
      for (var layer : page.path("layers")) {
        parts.add(layer.path("name").asString());
        layer.path("text").forEach(it -> parts.add(it.asString()));
      }
    }
    for (var part : parts) {
      room -= part.getBytes(StandardCharsets.UTF_8).length + 1;
      if (room < 0) {
        break;
      }
      if (!part.isBlank()) {
        text.append(part).append('\n');
      }
    }
    return text.toString();
  }
}
