package com.opspilot.mapper;

import com.opspilot.dto.response.TicketSlaAlertResponse;
import com.opspilot.model.TicketSlaAlert;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface TicketSlaAlertMapper {

    TicketSlaAlertResponse toResponse(TicketSlaAlert ticketSlaAlert);
}
