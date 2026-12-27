package com.schippernaasttilde.collab.messaging.adapter.out.persistence;

import com.schippernaasttilde.collab.messaging.application.port.out.ChannelRecord;
import org.mapstruct.Mapper;

@Mapper
interface ChannelMapper {

  ChannelEntity toEntity(ChannelRecord channel);

  ChannelRecord toRecord(ChannelEntity entity);
}
