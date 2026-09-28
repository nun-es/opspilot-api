package com.opspilot.mapper;

import com.opspilot.dto.response.MeResponse;
import com.opspilot.model.User;
import org.mapstruct.Mapper;

@Mapper(
        componentModel = "spring",
        uses = TenantMapper.class
)
public interface AuthMapper {

    MeResponse toMeResponse(User user);
}
