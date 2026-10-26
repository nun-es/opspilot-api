package com.opspilot.repository;
import com.opspilot.model.BusinessCalendar;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface BusinessCalendarRepository extends JpaRepository<BusinessCalendar,UUID>{
    List<BusinessCalendar> findAllByTenantIdOrderByNameAsc(UUID tenantId);
    Optional<BusinessCalendar> findByIdAndTenantId(UUID id,UUID tenantId);
    boolean existsByTenantIdAndNameIgnoreCaseAndIdNot(UUID tenantId,String name,UUID id);
}
