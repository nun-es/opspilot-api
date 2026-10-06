package com.opspilot.mapper;

import com.opspilot.dto.response.TicketResponse;
import com.opspilot.model.Ticket;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface TicketMapper {

    @Mapping(target = "managedServiceId", source = "service.id")
    @Mapping(target = "requesterId", source = "requester.id")
    @Mapping(target = "assignedUserId", source = "assignedUser.id")
    @Mapping(target = "teamId", source = "assignedTeam.id")
    @Mapping(target = "slaPolicyId", source = "slaPolicy.id")
    TicketResponse toResponse(Ticket ticket);

    List<TicketResponse> toResponseList(List<Ticket> tickets);
}
