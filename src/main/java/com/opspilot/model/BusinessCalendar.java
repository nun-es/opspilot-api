package com.opspilot.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.*;
import java.util.*;

@Getter
@Entity
@Table(name = "business_calendars", uniqueConstraints = {
        @UniqueConstraint(name = "uq_business_calendars_tenant_id", columnNames = {"tenant_id", "id"}),
        @UniqueConstraint(name = "uq_business_calendars_name", columnNames = {"tenant_id", "name"})
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BusinessCalendar implements TenantScoped {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, updatable = false) private Tenant tenant;
    @Column(name = "tenant_id", insertable = false, updatable = false) private UUID tenantId;
    @Column(nullable = false, length = 100) private String name;
    @Column(name = "time_zone", nullable = false, length = 80) private String timeZone;
    @Column(name = "twenty_four_seven", nullable = false) private boolean twentyFourSeven;
    @Column(nullable = false) private boolean active = true;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    @OneToMany(mappedBy = "calendar", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("dayOfWeek, startTime") private final List<BusinessCalendarPeriod> periods = new ArrayList<>();
    @OneToMany(mappedBy = "calendar", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("exceptionDate") private final List<BusinessCalendarException> exceptions = new ArrayList<>();

    public BusinessCalendar(Tenant tenant, String name, ZoneId zone, boolean twentyFourSeven) {
        this.tenant = Objects.requireNonNull(tenant);
        update(name, zone, twentyFourSeven);
    }

    public void update(String name, ZoneId zone, boolean twentyFourSeven) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Calendar name is required");
        this.name = name.trim(); this.timeZone = Objects.requireNonNull(zone).getId(); this.twentyFourSeven = twentyFourSeven;
        this.updatedAt = Instant.now();
    }

    public void replaceSchedule(List<SchedulePeriod> schedule, List<CalendarException> specialDates) {
        validateSchedule(schedule, specialDates);
        periods.clear(); exceptions.clear();
        schedule.forEach(p -> periods.add(new BusinessCalendarPeriod(this, p.dayOfWeek(), p.start(), p.end())));
        specialDates.forEach(e -> exceptions.add(new BusinessCalendarException(this, e.date(), e.name(), e.closed(), e.start(), e.end())));
        updatedAt = Instant.now();
    }

    public ZoneId zoneId() { return ZoneId.of(timeZone); }
    public List<TimeWindow> windows(LocalDate date) {
        if (twentyFourSeven) return List.of(new TimeWindow(LocalTime.MIN, LocalTime.MAX));
        Optional<BusinessCalendarException> special = exceptions.stream().filter(e -> e.getExceptionDate().equals(date)).findFirst();
        if (special.isPresent()) return special.get().isClosed() ? List.of() : List.of(new TimeWindow(special.get().getStartTime(), special.get().getEndTime()));
        int day = date.getDayOfWeek().getValue();
        return periods.stream().filter(p -> p.getDayOfWeek() == day).map(p -> new TimeWindow(p.getStartTime(), p.getEndTime())).toList();
    }

    private void validateSchedule(List<SchedulePeriod> schedule, List<CalendarException> specialDates) {
        if (!twentyFourSeven && (schedule == null || schedule.isEmpty())) throw new IllegalArgumentException("A non-24x7 calendar needs at least one working period");
        List<SchedulePeriod> values = schedule == null ? List.of() : schedule;
        for (SchedulePeriod p : values) {
            if (p.dayOfWeek() < 1 || p.dayOfWeek() > 7 || !p.start().isBefore(p.end())) throw new IllegalArgumentException("Invalid working period");
            boolean overlaps = values.stream().anyMatch(other -> other != p && other.dayOfWeek() == p.dayOfWeek() && p.start().isBefore(other.end()) && other.start().isBefore(p.end()));
            if (overlaps) throw new IllegalArgumentException("Working periods cannot overlap");
        }
        Set<LocalDate> dates = new HashSet<>();
        for (CalendarException e : specialDates == null ? List.<CalendarException>of() : specialDates) {
            if (!dates.add(e.date())) throw new IllegalArgumentException("Only one exception is allowed per date");
            if (!e.closed() && (e.start() == null || e.end() == null || !e.start().isBefore(e.end()))) throw new IllegalArgumentException("Open exceptions require valid hours");
        }
    }

    @PrePersist void create() { tenantId = tenant.getId(); Instant now = Instant.now(); createdAt = updatedAt = now; }
    @PreUpdate void touch() { updatedAt = Instant.now(); }
    public record SchedulePeriod(int dayOfWeek, LocalTime start, LocalTime end) {}
    public record CalendarException(LocalDate date, String name, boolean closed, LocalTime start, LocalTime end) {}
    public record TimeWindow(LocalTime start, LocalTime end) {}
}
