package com.schippernaasttilde.collab.assets.adapter.out.events;

import com.schippernaasttilde.collab.assets.AssetDeleted;
import com.schippernaasttilde.collab.assets.AssetUploaded;
import com.schippernaasttilde.collab.shared.events.AvroMapping;
import com.schippernaasttilde.collab.shared.events.EventHeaders;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The Avro records have the same names as our events, so they are written out in full here. */
@Configuration(proxyBeanMethods = false)
class AssetsAvroMappings {

  @Bean
  AvroMapping<AssetUploaded> assetUploadedToAvro() {
    return new AvroMapping<>(
        AssetUploaded.class,
        it ->
            new com.schippernaasttilde.collab.events.AssetUploaded(
                EventHeaders.of(it, it.workspaceId(), it.uploadedBy()),
                it.assetId(),
                com.schippernaasttilde.collab.events.AssetOwnerType.valueOf(it.ownerType().name()),
                it.ownerId(),
                it.objectKey(),
                it.fileName(),
                it.contentType(),
                it.sizeBytes()));
  }

  @Bean
  AvroMapping<AssetDeleted> assetDeletedToAvro() {
    return new AvroMapping<>(
        AssetDeleted.class,
        it ->
            new com.schippernaasttilde.collab.events.AssetDeleted(
                EventHeaders.of(it, it.workspaceId(), it.actorId()), it.assetId(), it.objectKey()));
  }
}
