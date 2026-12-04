package com.opspilot.mapper;

import com.opspilot.dto.response.TicketAttachmentResponse;
import com.opspilot.model.TicketAttachment;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface TicketAttachmentMapper {

    TicketAttachmentResponse toResponse(TicketAttachment attachment);

    List<TicketAttachmentResponse> toResponseList(
            List<TicketAttachment> attachments
    );
}
