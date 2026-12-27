package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.application.port.out.UserRecord;
import org.mapstruct.Mapper;

@Mapper
interface UserMapper {
  UserEntity toEntity(UserRecord user);

  UserRecord toRecord(UserEntity entity);
}
