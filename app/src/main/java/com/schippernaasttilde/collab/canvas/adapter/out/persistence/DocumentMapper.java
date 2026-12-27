package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import com.schippernaasttilde.collab.canvas.application.port.out.DocumentRecord;
import org.mapstruct.Mapper;

@Mapper
interface DocumentMapper {

  DocumentEntity toEntity(DocumentRecord document);

  DocumentRecord toRecord(DocumentEntity entity);
}
