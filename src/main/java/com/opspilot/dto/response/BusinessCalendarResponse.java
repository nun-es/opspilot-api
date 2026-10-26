package com.opspilot.dto.response;
import java.time.*;
import java.util.*;
public record BusinessCalendarResponse(UUID id,String name,String timeZone,boolean twentyFourSeven,boolean active,
        List<Period> periods,List<ExceptionDay> exceptions,Instant createdAt,Instant updatedAt){
    public record Period(UUID id,int dayOfWeek,LocalTime start,LocalTime end){}
    public record ExceptionDay(UUID id,LocalDate date,String name,boolean closed,LocalTime start,LocalTime end){}
}
