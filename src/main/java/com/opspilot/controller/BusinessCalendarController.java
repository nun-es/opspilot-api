package com.opspilot.controller;
import com.opspilot.dto.request.BusinessCalendarRequest;
import com.opspilot.dto.response.BusinessCalendarResponse;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.BusinessCalendarService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController @RequestMapping("/api/v1/business-calendars") @RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
public class BusinessCalendarController{
 private final BusinessCalendarService service;
 @GetMapping public List<BusinessCalendarResponse> list(@AuthenticationPrincipal Jwt jwt){return service.list(CurrentUser.getTenantId(jwt));}
 @GetMapping("/{id}") public BusinessCalendarResponse find(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt){return service.find(id,CurrentUser.getTenantId(jwt));}
 @PostMapping public ResponseEntity<BusinessCalendarResponse> create(@Valid @RequestBody BusinessCalendarRequest r,@AuthenticationPrincipal Jwt jwt){return ResponseEntity.status(HttpStatus.CREATED).body(service.create(CurrentUser.getTenantId(jwt),r));}
 @PutMapping("/{id}") public BusinessCalendarResponse update(@PathVariable UUID id,@Valid @RequestBody BusinessCalendarRequest r,@AuthenticationPrincipal Jwt jwt){return service.update(id,CurrentUser.getTenantId(jwt),r);}
 @DeleteMapping("/{id}") public ResponseEntity<Void> delete(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt){service.delete(id,CurrentUser.getTenantId(jwt));return ResponseEntity.noContent().build();}
}
