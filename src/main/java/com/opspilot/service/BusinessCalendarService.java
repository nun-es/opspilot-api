package com.opspilot.service;
import com.opspilot.dto.request.BusinessCalendarRequest;
import com.opspilot.dto.response.BusinessCalendarResponse;
import com.opspilot.exception.TenantNotFoundException;
import com.opspilot.model.*;
import com.opspilot.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.ZoneId;
import java.time.DateTimeException;
import java.util.*;

@Service @RequiredArgsConstructor
public class BusinessCalendarService {
    private final BusinessCalendarRepository repository; private final TenantRepository tenantRepository;
    @Transactional public BusinessCalendarResponse create(UUID tenantId,BusinessCalendarRequest request){Tenant tenant=tenantRepository.findById(tenantId).orElseThrow(TenantNotFoundException::new);BusinessCalendar value=new BusinessCalendar(tenant,request.name(),zone(request.timeZone()),request.twentyFourSeven());apply(value,request);return toResponse(repository.save(value));}
    @Transactional public BusinessCalendarResponse update(UUID id,UUID tenantId,BusinessCalendarRequest request){BusinessCalendar value=get(id,tenantId);value.update(request.name(),zone(request.timeZone()),request.twentyFourSeven());apply(value,request);return toResponse(value);}
    @Transactional(readOnly=true) public List<BusinessCalendarResponse> list(UUID tenantId){return repository.findAllByTenantIdOrderByNameAsc(tenantId).stream().map(this::toResponse).toList();}
    @Transactional(readOnly=true) public BusinessCalendarResponse find(UUID id,UUID tenantId){return toResponse(get(id,tenantId));}
    @Transactional public void delete(UUID id,UUID tenantId){repository.delete(get(id,tenantId));}
    private void apply(BusinessCalendar value,BusinessCalendarRequest request){value.replaceSchedule(request.periods().stream().map(p->new BusinessCalendar.SchedulePeriod(p.dayOfWeek(),p.start(),p.end())).toList(),request.exceptions().stream().map(e->new BusinessCalendar.CalendarException(e.date(),e.name(),e.closed(),e.start(),e.end())).toList());}
    private BusinessCalendar get(UUID id,UUID tenantId){return repository.findByIdAndTenantId(id,tenantId).orElseThrow(()->new NoSuchElementException("Business calendar not found"));}
    private ZoneId zone(String id){try{return ZoneId.of(id);}catch(DateTimeException e){throw new IllegalArgumentException("Invalid IANA time zone");}}
    private BusinessCalendarResponse toResponse(BusinessCalendar c){return new BusinessCalendarResponse(c.getId(),c.getName(),c.getTimeZone(),c.isTwentyFourSeven(),c.isActive(),c.getPeriods().stream().map(p->new BusinessCalendarResponse.Period(p.getId(),p.getDayOfWeek(),p.getStartTime(),p.getEndTime())).toList(),c.getExceptions().stream().map(e->new BusinessCalendarResponse.ExceptionDay(e.getId(),e.getExceptionDate(),e.getName(),e.isClosed(),e.getStartTime(),e.getEndTime())).toList(),c.getCreatedAt(),c.getUpdatedAt());}
}
