package com.opspilot.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

@Getter @Entity @Table(name="business_calendar_exceptions") @NoArgsConstructor(access=AccessLevel.PROTECTED)
public class BusinessCalendarException {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @ManyToOne(fetch=FetchType.LAZY, optional=false) @JoinColumn(name="calendar_id",nullable=false) private BusinessCalendar calendar;
    @Column(name="exception_date",nullable=false) private LocalDate exceptionDate;
    @Column(nullable=false,length=150) private String name;
    @Column(nullable=false) private boolean closed;
    @Column(name="start_time") private LocalTime startTime;
    @Column(name="end_time") private LocalTime endTime;
    BusinessCalendarException(BusinessCalendar calendar,LocalDate date,String name,boolean closed,LocalTime start,LocalTime end){this.calendar=calendar;this.exceptionDate=date;this.name=name==null?"Exception":name;this.closed=closed;this.startTime=start;this.endTime=end;}
}
