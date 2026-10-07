package com.opspilot.mapper;

import com.opspilot.dto.response.TicketAiAnalysisResponse;
import com.opspilot.model.TicketAiAnalysis;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface TicketAiAnalysisMapper {

    @Mapping(target = "ticketId", source = "ticket.id")
    TicketAiAnalysisResponse toResponse(
            TicketAiAnalysis analysis
    );
}
