package com.opspilot.mapper;

import com.opspilot.dto.response.UserResponse;
import com.opspilot.model.User;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface UserMapper {

    UserResponse toResponse(User user);

    List<UserResponse> toResponseList(List<User> users);
}
