package com.schippernaasttilde.collab.assets.adapter.out.persistence;

import com.schippernaasttilde.collab.assets.domain.model.Asset;
import org.mapstruct.Mapper;

@Mapper
interface AssetMapper {
  AssetEntity toEntity(Asset.State state);

  Asset.State toState(AssetEntity entity);
}
