package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.domain.model.User;
import org.mapstruct.Mapper;

@Mapper
interface UserMapper {
  UserEntity toEntity(User.State state);

  User.State toState(UserEntity entity);
}
