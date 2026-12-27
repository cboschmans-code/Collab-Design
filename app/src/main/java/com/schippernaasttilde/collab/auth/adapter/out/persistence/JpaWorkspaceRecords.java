package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.application.port.out.WorkspaceRecord;
import com.schippernaasttilde.collab.auth.application.port.out.WorkspaceRecords;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class JpaWorkspaceRecords implements WorkspaceRecords {

  private final JpaWorkspaces workspaces;
  private final WorkspaceMapper mapper;

  JpaWorkspaceRecords(JpaWorkspaces workspaces, WorkspaceMapper mapper) {
    this.workspaces = workspaces;
    this.mapper = mapper;
  }

  @Override
  public Optional<WorkspaceRecord> findById(UUID id) {
    return workspaces.findById(id).map(mapper::toRecord);
  }

  @Override
  public boolean isSlugTaken(String slug) {
    return workspaces.existsBySlug(slug);
  }

  @Override
  public void save(WorkspaceRecord workspace) {
    workspaces.save(mapper.toEntity(workspace));
  }
}
