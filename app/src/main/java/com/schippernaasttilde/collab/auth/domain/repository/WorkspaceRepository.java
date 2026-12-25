package com.schippernaasttilde.collab.auth.domain.repository;

import com.schippernaasttilde.collab.auth.domain.model.Workspace;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceSlug;
import java.util.Optional;
import org.jmolecules.ddd.annotation.Repository;

@Repository
public interface WorkspaceRepository {

  Optional<Workspace> findById(WorkspaceId id);

  /** Also by a deleted workspace. */
  boolean isSlugTaken(WorkspaceSlug slug);

  void save(Workspace workspace);
}
