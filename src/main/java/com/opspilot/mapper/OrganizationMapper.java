package com.opspilot.mapper;

import com.opspilot.dto.response.CreateOrganizationResponse;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(
        componentModel = "spring",
        uses = {
                TenantMapper.class,
                UserMapper.class
        }
)
public interface OrganizationMapper {

    @Mapping(source = "tenant", target = "organization")
    @Mapping(source = "admin", target = "admin")
    CreateOrganizationResponse toResponse(Tenant tenant, User admin);
}
