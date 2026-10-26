package com.opspilot.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalTime;
import java.util.UUID;

@Getter @Entity @Table(name="business_calendar_periods") @NoArgsConstructor(access=AccessLevel.PROTECTED)
public class BusinessCalendarPeriod {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @ManyToOne(fetch=FetchType.LAZY, optional=false) @JoinColumn(name="calendar_id", nullable=false) private BusinessCalendar calendar;
    @Column(name="day_of_week", nullable=false) private int dayOfWeek;
    @Column(name="start_time", nullable=false) private LocalTime startTime;
    @Column(name="end_time", nullable=false) private LocalTime endTime;
    BusinessCalendarPeriod(BusinessCalendar calendar,int dayOfWeek,LocalTime start,LocalTime end){this.calendar=calendar;this.dayOfWeek=dayOfWeek;this.startTime=start;this.endTime=end;}
}
