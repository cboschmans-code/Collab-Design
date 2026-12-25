package com.schippernaasttilde.collab.messaging.adapter.out.persistence;

import com.schippernaasttilde.collab.messaging.domain.model.Message;
import org.mapstruct.Mapper;

@Mapper
interface MessageMapper {

  MessageEntity toEntity(Message.State state);

  Message.State toState(MessageEntity entity);
}
