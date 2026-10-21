package com.opspilot.mapper;

import com.opspilot.dto.response.TicketSlaAlertResponse;
import com.opspilot.model.TicketSlaAlert;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface TicketSlaAlertMapper {

    @Mapping(target = "recipientName", source = "recipientUser.name")
    TicketSlaAlertResponse toResponse(TicketSlaAlert ticketSlaAlert);
}
