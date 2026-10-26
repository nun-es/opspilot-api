package com.opspilot.service;
import com.opspilot.model.BusinessCalendar;
import org.springframework.stereotype.Service;
import java.time.*;

@Service
public class BusinessTimeCalculator {
    private final Clock clock;
    public BusinessTimeCalculator(){this(Clock.systemUTC());}
    public BusinessTimeCalculator(Clock clock){this.clock=clock;}
    public Instant now(){return clock.instant();}
    public Instant addMinutes(Instant start,long minutes,BusinessCalendar calendar){
        if(minutes<0)throw new IllegalArgumentException("Minutes cannot be negative");
        if(calendar==null||calendar.isTwentyFourSeven())return start.plus(Duration.ofMinutes(minutes));
        ZoneId zone=calendar.zoneId(); ZonedDateTime cursor=start.atZone(zone); long remaining=minutes;
        for(int guard=0;guard<3660;guard++){
            LocalDate date=cursor.toLocalDate();
            for(BusinessCalendar.TimeWindow window:calendar.windows(date)){
                ZonedDateTime from=ZonedDateTime.of(date,window.start(),zone);
                ZonedDateTime to=window.end().equals(LocalTime.MAX)?date.plusDays(1).atStartOfDay(zone):ZonedDateTime.of(date,window.end(),zone);
                if(!cursor.isBefore(to)){continue;}
                ZonedDateTime effective=cursor.isAfter(from)?cursor:from;
                long available=Duration.between(effective,to).toMinutes();
                if(remaining<=available)return effective.plusMinutes(remaining).toInstant();
                remaining-=available;
            }
            cursor=date.plusDays(1).atStartOfDay(zone);
        }
        throw new IllegalStateException("Calendar has no reachable working time");
    }
    public boolean isWithinBusinessHours(Instant instant,BusinessCalendar calendar){
        if(calendar==null||calendar.isTwentyFourSeven())return true;
        ZonedDateTime value=instant.atZone(calendar.zoneId());
        return calendar.windows(value.toLocalDate()).stream().anyMatch(w->!value.toLocalTime().isBefore(w.start())&&value.toLocalTime().isBefore(w.end()));
    }
}
