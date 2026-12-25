package com.schippernaasttilde.collab.messaging.adapter.out.persistence;

import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import org.mapstruct.Mapper;

@Mapper
interface ChannelMapper {

  ChannelEntity toEntity(Channel.State state);

  Channel.State toState(ChannelEntity entity);
}
