package com.opspilot.service;

import com.opspilot.model.BusinessCalendar;
import com.opspilot.model.Tenant;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class BusinessTimeCalculatorTest {
    private final BusinessTimeCalculator calculator = new BusinessTimeCalculator(Clock.fixed(Instant.parse("2026-10-26T12:00:00Z"), ZoneOffset.UTC));

    @Test void crossesLunchAndWeekendUsingCalendarZone() {
        BusinessCalendar calendar = weekdays("America/Fortaleza");
        Instant fridayAtFive = ZonedDateTime.of(2026,10,30,17,0,0,0,calendar.zoneId()).toInstant();
        assertThat(calculator.addMinutes(fridayAtFive,240,calendar))
                .isEqualTo(ZonedDateTime.of(2026,11,2,11,0,0,0,calendar.zoneId()).toInstant());
        Instant beforeLunch = ZonedDateTime.of(2026,10,26,11,30,0,0,calendar.zoneId()).toInstant();
        assertThat(calculator.addMinutes(beforeLunch,120,calendar))
                .isEqualTo(ZonedDateTime.of(2026,10,26,14,30,0,0,calendar.zoneId()).toInstant());
    }

    @Test void closedExceptionSkipsHoliday() {
        BusinessCalendar calendar = weekdays("America/Fortaleza");
        calendar.replaceSchedule(schedule(), List.of(new BusinessCalendar.CalendarException(LocalDate.of(2026,11,2),"Finados",true,null,null)));
        Instant start = ZonedDateTime.of(2026,10,30,17,0,0,0,calendar.zoneId()).toInstant();
        assertThat(calculator.addMinutes(start,120,calendar))
                .isEqualTo(ZonedDateTime.of(2026,11,3,9,0,0,0,calendar.zoneId()).toInstant());
    }

    @Test void handlesDstAndTwentyFourSeven() {
        BusinessCalendar ny = weekdays("America/New_York");
        Instant beforeDst = ZonedDateTime.of(2026,3,6,16,0,0,0,ny.zoneId()).toInstant();
        assertThat(calculator.addMinutes(beforeDst,120,ny))
                .isEqualTo(ZonedDateTime.of(2026,3,9,10,0,0,0,ny.zoneId()).toInstant());
        BusinessCalendar always = new BusinessCalendar(new Tenant("Acme","acme-247"),"24x7",ZoneId.of("America/New_York"),true);
        always.replaceSchedule(List.of(),List.of());
        assertThat(calculator.addMinutes(Instant.parse("2026-03-08T06:30:00Z"),120,always))
                .isEqualTo(Instant.parse("2026-03-08T08:30:00Z"));
    }

    @Test void rejectsOverlappingOrEmptySchedules() {
        BusinessCalendar calendar = new BusinessCalendar(new Tenant("Acme","acme-invalid"),"Invalid",ZoneId.of("UTC"),false);
        assertThatThrownBy(() -> calendar.replaceSchedule(List.of(),List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> calendar.replaceSchedule(List.of(
                new BusinessCalendar.SchedulePeriod(1,LocalTime.of(8,0),LocalTime.of(12,0)),
                new BusinessCalendar.SchedulePeriod(1,LocalTime.of(11,0),LocalTime.of(13,0))),List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private BusinessCalendar weekdays(String zone){BusinessCalendar c=new BusinessCalendar(new Tenant("Acme","acme-"+UUID.randomUUID()),"Office",ZoneId.of(zone),false);c.replaceSchedule(schedule(),List.of());return c;}
    private List<BusinessCalendar.SchedulePeriod> schedule(){List<BusinessCalendar.SchedulePeriod> result=new ArrayList<>();for(int day=1;day<=5;day++){result.add(new BusinessCalendar.SchedulePeriod(day,LocalTime.of(8,0),LocalTime.of(12,0)));result.add(new BusinessCalendar.SchedulePeriod(day,LocalTime.of(13,0),LocalTime.of(18,0)));}return result;}
}
