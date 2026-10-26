package com.opspilot.dto.response;
import java.util.UUID;
public record TicketSlaContextResponse(UUID calendarId,String calendarName,String timeZone,boolean withinBusinessHours,boolean twentyFourSeven){}
