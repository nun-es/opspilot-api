package com.opspilot.mapper;

import com.opspilot.dto.response.ManagedServiceResponse;
import com.opspilot.model.ManagedService;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface ManagedServiceMapper {

    ManagedServiceResponse toResponse(ManagedService managedService);

    List<ManagedServiceResponse> toResponseList(List<ManagedService> managedServices);
}
