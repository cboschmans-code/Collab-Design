package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.out.WorkspaceRecords;
import com.schippernaasttilde.collab.auth.domain.model.Workspace;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceSlug;
import com.schippernaasttilde.collab.auth.domain.repository.WorkspaceRepository;
import java.util.Optional;

/** Turns stored records into aggregates and back, so that adapters never see the domain. */
public class StoredWorkspaceRepository implements WorkspaceRepository {

  private final WorkspaceRecords records;

  public StoredWorkspaceRepository(WorkspaceRecords records) {
    this.records = records;
  }

  @Override
  public Optional<Workspace> findById(WorkspaceId id) {
    return records.findById(id.value()).map(WorkspaceRecordMapper::toDomain);
  }

  @Override
  public boolean isSlugTaken(WorkspaceSlug slug) {
    return records.isSlugTaken(slug.value());
  }

  @Override
  public void save(Workspace workspace) {
    records.save(WorkspaceRecordMapper.toRecord(workspace));
  }
}
