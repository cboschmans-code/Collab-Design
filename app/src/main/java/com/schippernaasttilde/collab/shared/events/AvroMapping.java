package com.schippernaasttilde.collab.shared.events;

import java.util.function.Function;
import org.apache.avro.specific.SpecificRecord;

/** How an event looks on Kafka. A module registers one bean per externalized event. */
public record AvroMapping<E>(Class<E> type, Function<E, SpecificRecord> toAvro) {}
