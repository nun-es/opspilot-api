package com.opspilot.mapper;

import com.opspilot.dto.response.TicketHistoryResponse;
import com.opspilot.model.TicketHistory;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface TicketHistoryMapper {

    @Mapping(target = "userId", source = "user.id")
    @Mapping(target = "userName", source = "user.name")
    TicketHistoryResponse toResponse(TicketHistory ticketHistory);

    List<TicketHistoryResponse> toResponseList(
            List<TicketHistory> ticketHistories
    );
}