package com.opspilot.mapper;

import com.opspilot.dto.response.TicketCommentResponse;
import com.opspilot.model.TicketComment;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface TicketCommentMapper {

    @Mapping(target = "authorId", source = "author.id")
    @Mapping(target = "authorName", source = "author.name")
    TicketCommentResponse toResponse(TicketComment ticketComment);

    List<TicketCommentResponse> toResponseList(
            List<TicketComment> ticketComments
    );
}
