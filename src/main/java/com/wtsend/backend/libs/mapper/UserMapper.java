package com.wtsend.backend.libs.mapper;

import org.mapstruct.Mapper;

import com.wtsend.backend.dto.response.FriendResponse;
import com.wtsend.backend.dto.response.UserResponse;
import com.wtsend.backend.model.User;

@Mapper(componentModel = "spring")
public interface UserMapper {
  UserResponse toResponse(User user);

  FriendResponse toFriendResponse(User user);
}
