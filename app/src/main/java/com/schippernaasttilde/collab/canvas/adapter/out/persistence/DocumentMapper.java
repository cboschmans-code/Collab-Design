package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import org.mapstruct.Mapper;

@Mapper
interface DocumentMapper {

  DocumentEntity toEntity(CanvasDocument.State state);

  CanvasDocument.State toState(DocumentEntity entity);
}
