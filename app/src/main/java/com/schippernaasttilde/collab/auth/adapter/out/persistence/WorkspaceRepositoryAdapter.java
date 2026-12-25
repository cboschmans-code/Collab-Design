package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.domain.model.Workspace;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceSlug;
import com.schippernaasttilde.collab.auth.domain.repository.WorkspaceRepository;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
class WorkspaceRepositoryAdapter implements WorkspaceRepository {

  private final JpaWorkspaces workspaces;
  private final WorkspaceMapper mapper;

  WorkspaceRepositoryAdapter(JpaWorkspaces workspaces, WorkspaceMapper mapper) {
    this.workspaces = workspaces;
    this.mapper = mapper;
  }

  @Override
  public Optional<Workspace> findById(WorkspaceId id) {
    return workspaces.findById(id.value()).map(mapper::toState).map(Workspace::restore);
  }

  @Override
  public boolean isSlugTaken(WorkspaceSlug slug) {
    return workspaces.existsBySlug(slug.value());
  }

  @Override
  public void save(Workspace workspace) {
    workspaces.save(mapper.toEntity(workspace.state()));
  }
}
