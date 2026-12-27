package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.application.port.out.WorkspaceRecord;
import org.mapstruct.Mapper;

@Mapper
interface WorkspaceMapper {
  WorkspaceEntity toEntity(WorkspaceRecord workspace);

  WorkspaceRecord toRecord(WorkspaceEntity entity);
}
