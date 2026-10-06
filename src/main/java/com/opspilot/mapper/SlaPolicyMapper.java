package com.opspilot.mapper;

import com.opspilot.dto.response.SlaPolicyResponse;
import com.opspilot.model.SlaPolicy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface SlaPolicyMapper {

    @Mapping(target = "managedServiceId", source = "managedServiceId")
    SlaPolicyResponse toResponse(SlaPolicy slaPolicy);

    List<SlaPolicyResponse> toResponseList(List<SlaPolicy> slaPolicies);
}
