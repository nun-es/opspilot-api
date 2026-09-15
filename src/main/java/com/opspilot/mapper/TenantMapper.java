package com.opspilot.mapper;

import com.opspilot.dto.response.TenantResponse;
import com.opspilot.model.Tenant;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface TenantMapper {

    TenantResponse toResponse(Tenant tenant);

    List<TenantResponse> toResponseList(List<Tenant> tenants);
}
