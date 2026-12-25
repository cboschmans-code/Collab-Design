package com.schippernaasttilde.collab.auth.adapter.out.events;

import com.schippernaasttilde.collab.auth.MemberAdded;
import com.schippernaasttilde.collab.auth.MemberRemoved;
import com.schippernaasttilde.collab.auth.RoleChanged;
import com.schippernaasttilde.collab.auth.WorkspaceDeleted;
import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.shared.events.AvroMapping;
import com.schippernaasttilde.collab.shared.events.EventHeaders;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The Avro records have the same names as our events, so they are written out in full here. */
@Configuration(proxyBeanMethods = false)
class AuthAvroMappings {

  @Bean
  AvroMapping<MemberAdded> memberAddedToAvro() {
    return new AvroMapping<>(
        MemberAdded.class,
        it ->
            new com.schippernaasttilde.collab.events.MemberAdded(
                EventHeaders.of(it, it.workspaceId(), it.actorId()), it.userId(), role(it.role())));
  }

  @Bean
  AvroMapping<MemberRemoved> memberRemovedToAvro() {
    return new AvroMapping<>(
        MemberRemoved.class,
        it ->
            new com.schippernaasttilde.collab.events.MemberRemoved(
                EventHeaders.of(it, it.workspaceId(), it.actorId()), it.userId()));
  }

  @Bean
  AvroMapping<RoleChanged> roleChangedToAvro() {
    return new AvroMapping<>(
        RoleChanged.class,
        it ->
            new com.schippernaasttilde.collab.events.RoleChanged(
                EventHeaders.of(it, it.workspaceId(), it.actorId()), it.userId(), role(it.role())));
  }

  @Bean
  AvroMapping<WorkspaceDeleted> workspaceDeletedToAvro() {
    return new AvroMapping<>(
        WorkspaceDeleted.class,
        it ->
            new com.schippernaasttilde.collab.events.WorkspaceDeleted(
                EventHeaders.of(it, it.workspaceId(), it.actorId())));
  }

  private static com.schippernaasttilde.collab.events.WorkspaceRole role(WorkspaceRole role) {
    return com.schippernaasttilde.collab.events.WorkspaceRole.valueOf(role.name());
  }
}
