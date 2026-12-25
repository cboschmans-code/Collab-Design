package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.domain.model.Workspace;
import org.mapstruct.Mapper;

@Mapper
interface WorkspaceMapper {
  WorkspaceEntity toEntity(Workspace.State state);

  Workspace.State toState(WorkspaceEntity entity);
}
