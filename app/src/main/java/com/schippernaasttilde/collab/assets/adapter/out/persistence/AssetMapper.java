package com.schippernaasttilde.collab.assets.adapter.out.persistence;

import com.schippernaasttilde.collab.assets.application.port.out.AssetRecord;
import org.mapstruct.Mapper;

@Mapper
interface AssetMapper {
  AssetEntity toEntity(AssetRecord asset);

  AssetRecord toRecord(AssetEntity entity);
}
