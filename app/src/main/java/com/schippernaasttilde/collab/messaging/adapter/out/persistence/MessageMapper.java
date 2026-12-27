package com.schippernaasttilde.collab.messaging.adapter.out.persistence;

import com.schippernaasttilde.collab.messaging.application.port.out.MessageRecord;
import org.mapstruct.Mapper;

@Mapper
interface MessageMapper {

  MessageEntity toEntity(MessageRecord message);

  MessageRecord toRecord(MessageEntity entity);
}
