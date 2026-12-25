package com.schippernaasttilde.collab.auth.adapter.out.events;

import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.auth.MemberAdded;
import com.schippernaasttilde.collab.auth.MemberRemoved;
import com.schippernaasttilde.collab.auth.RoleChanged;
import com.schippernaasttilde.collab.auth.WorkspaceDeleted;
import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.shared.events.TrustedAvroClasses;
import io.confluent.kafka.serializers.KafkaAvroDeserializer;
import io.confluent.kafka.serializers.KafkaAvroSerializer;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.avro.specific.SpecificRecord;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Sends every event through the serializer that production uses. */
class AuthAvroMappingsTests {

  private static final Map<String, Object> CONFIG =
      Map.of("schema.registry.url", "mock://avro-mappings", "specific.avro.reader", true);

  private final AuthAvroMappings mappings = new AuthAvroMappings();
  private final UUID id = UUID.randomUUID();
  private final Instant now = Instant.parse("2027-01-04T09:00:00.123456Z");

  @BeforeAll
  static void trustOurEvents() {
    TrustedAvroClasses.register();
  }

  @Test
  void survivesTheTripThroughKafka() {
    var role = WorkspaceRole.GUEST;
    var records =
        List.of(
            mappings
                .memberAddedToAvro()
                .toAvro()
                .apply(new MemberAdded(id, now, id, id, role, null)),
            mappings.memberRemovedToAvro().toAvro().apply(new MemberRemoved(id, now, id, id, id)),
            mappings.roleChangedToAvro().toAvro().apply(new RoleChanged(id, now, id, id, role, id)),
            mappings
                .workspaceDeletedToAvro()
                .toAvro()
                .apply(new WorkspaceDeleted(id, now, id, id)));

    for (var record : records) {
      assertThat(send(record).toString()).isEqualTo(record.toString());
    }
  }

  private static Object send(SpecificRecord record) {
    try (var serializer = new KafkaAvroSerializer();
        var deserializer = new KafkaAvroDeserializer()) {
      serializer.configure(CONFIG, false);
      deserializer.configure(CONFIG, false);
      return deserializer.deserialize("topic", serializer.serialize("topic", record));
    }
  }
}
