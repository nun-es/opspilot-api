package com.opspilot.controller;

import com.opspilot.config.SecurityConfig;
import com.opspilot.dto.response.IncidentResponse;
import com.opspilot.enums.*;
import com.opspilot.service.IncidentRealtimeService;
import com.opspilot.service.IncidentService;
import com.opspilot.service.IncidentContainmentCopilotService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(IncidentController.class) @Import(SecurityConfig.class)
class IncidentControllerTest {
 @Autowired MockMvc mvc; @MockitoBean IncidentService service; @MockitoBean IncidentContainmentCopilotService containmentService; @MockitoBean IncidentRealtimeService realtimeService; @MockitoBean UserDetailsService userDetailsService; @MockitoBean JwtDecoder jwtDecoder;
 @Test void agentCanListOnlyThroughTenantAndUserScopedService() throws Exception {UUID tenant=UUID.randomUUID(),user=UUID.randomUUID();when(service.findPage(eq(tenant),eq(user),eq(false),isNull(),isNull(),isNull(),eq("created-desc"),any())).thenReturn(new PageImpl<>(List.of(response())));mvc.perform(get("/api/v1/incidents").with(auth(tenant,user,"AGENT"))).andExpect(status().isOk()).andExpect(jsonPath("$.content[0].status").value("SUGGESTED"));verify(service).findPage(eq(tenant),eq(user),eq(false),isNull(),isNull(),isNull(),eq("created-desc"),any());}
 @Test void customerCannotAccessIncidentCenter() throws Exception {mvc.perform(get("/api/v1/incidents").with(auth(UUID.randomUUID(),UUID.randomUUID(),"CUSTOMER"))).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));verifyNoInteractions(service);}
 @Test void agentCannotConfirmOrReject() throws Exception {UUID id=UUID.randomUUID();RequestPostProcessor agent=auth(UUID.randomUUID(),UUID.randomUUID(),"AGENT");mvc.perform(post("/api/v1/incidents/{id}/confirm",id).with(agent)).andExpect(status().isForbidden());mvc.perform(post("/api/v1/incidents/{id}/reject",id).with(auth(UUID.randomUUID(),UUID.randomUUID(),"AGENT"))).andExpect(status().isForbidden());verifyNoInteractions(service);}
 @Test void managerCanConfirmWithinJwtTenant() throws Exception {UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),id=UUID.randomUUID();when(service.confirm(id,tenant,user)).thenReturn(response());mvc.perform(post("/api/v1/incidents/{id}/confirm",id).with(auth(tenant,user,"MANAGER"))).andExpect(status().isOk());verify(service).confirm(id,tenant,user);}
 @Test void validatesFiltersAndPagination() throws Exception {mvc.perform(get("/api/v1/incidents").param("size","101").with(auth(UUID.randomUUID(),UUID.randomUUID(),"ADMIN"))).andExpect(status().isBadRequest());mvc.perform(get("/api/v1/incidents").param("status","UNKNOWN").with(auth(UUID.randomUUID(),UUID.randomUUID(),"ADMIN"))).andExpect(status().isBadRequest());}
 @Test void containmentUsesJwtScopeAndBlocksCustomers() throws Exception {UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),id=UUID.randomUUID();when(containmentService.get(id,tenant,user,false)).thenReturn(new com.opspilot.dto.response.IncidentContainmentResponse(Instant.now(),new com.opspilot.dto.response.IncidentContainmentResponse.Summary(0,0,0,0,0,null),List.of(),new com.opspilot.dto.response.IncidentContainmentResponse.Hypothesis("UNCONFIRMED","Cause unknown"),"NOT_REQUESTED",null,List.of(),"UNKNOWN"));mvc.perform(get("/api/v1/incidents/{id}/containment",id).with(auth(tenant,user,"AGENT"))).andExpect(status().isOk()).andExpect(jsonPath("$.summary.relatedTickets").value(0));verify(containmentService).get(id,tenant,user,false);mvc.perform(post("/api/v1/incidents/{id}/containment/recommendations",id).with(auth(tenant,user,"CUSTOMER"))).andExpect(status().isForbidden());verify(containmentService,never()).generate(any(),any(),any(),anyBoolean());}
 private RequestPostProcessor auth(UUID tenant,UUID user,String role){return jwt().jwt(j->j.subject(user.toString()).claim("tenantId",tenant.toString())).authorities(new SimpleGrantedAuthority("ROLE_"+role));}
 private IncidentResponse response(){Instant now=Instant.now();return new IncidentResponse(UUID.randomUUID(),"INC-0001","Payment failure","Related",IncidentStatus.SUGGESTED,IncidentSeverity.HIGH,null,null,"Rules",3,List.of(),now,now,null,null,null,null);}
}
