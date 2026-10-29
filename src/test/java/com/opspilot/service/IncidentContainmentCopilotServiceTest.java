package com.opspilot.service;

import com.opspilot.ai.OllamaIncidentContainmentProvider;
import com.opspilot.dto.ai.IncidentContainmentAiResult;
import com.opspilot.dto.response.IncidentContainmentResponse;
import com.opspilot.dto.response.IncidentResponse;
import com.opspilot.dto.response.IncidentTicketResponse;
import com.opspilot.enums.*;
import com.opspilot.exception.AiProviderTransientException;
import com.opspilot.exception.IncidentNotFoundException;
import com.opspilot.model.*;
import com.opspilot.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IncidentContainmentCopilotServiceTest {
    @Mock IncidentService incidentService;
    @Mock TicketRepository ticketRepository;
    @Mock TicketSimilarityService similarityService;
    @Mock OllamaIncidentContainmentProvider aiProvider;
    @Mock IncidentContainmentAnalysisRepository analysisRepository;
    IncidentContainmentCopilotService service;
    UUID tenantId = UUID.randomUUID(), userId = UUID.randomUUID(), incidentId = UUID.randomUUID();
    Tenant tenant;

    @BeforeEach void setup() {
        service = new IncidentContainmentCopilotService(incidentService, ticketRepository,
                new IncidentContainmentPriorityService(), similarityService, aiProvider, analysisRepository, new ObjectMapper());
        tenant = new Tenant("Acme", "acme-containment");
        ReflectionTestUtils.setField(tenant, "id", tenantId);
    }

    @Test void emptyIncidentHasNoPrioritiesAndDoesNotCallAi() {
        stubIncident(List.of());
        IncidentContainmentResponse response = service.generate(incidentId, tenantId, userId, true);
        assertEquals(0, response.summary().relatedTickets());
        assertEquals("NOT_REQUESTED", response.analysisStatus());
        verifyNoInteractions(similarityService, aiProvider);
    }

    @Test void countsAndOrdersBreachedRiskAndUnassignedTickets() {
        Ticket breached = ticket("Breached", TicketPriority.MEDIUM, false);
        Ticket risk = ticket("Risk", TicketPriority.HIGH, true);
        Ticket normal = ticket("Normal", TicketPriority.CRITICAL, true);
        Instant now = Instant.now();
        ReflectionTestUtils.setField(breached, "resolutionDueAt", now.minus(5, ChronoUnit.MINUTES));
        ReflectionTestUtils.setField(breached, "resolutionWarningAt", now.minus(20, ChronoUnit.MINUTES));
        ReflectionTestUtils.setField(risk, "resolutionDueAt", now.plus(15, ChronoUnit.MINUTES));
        ReflectionTestUtils.setField(risk, "resolutionWarningAt", now.minus(5, ChronoUnit.MINUTES));
        stubIncident(List.of(normal, risk, breached));
        IncidentContainmentResponse response = service.get(incidentId, tenantId, userId, true);
        assertEquals(3, response.summary().relatedTickets());
        assertEquals(1, response.summary().slaAtRisk());
        assertEquals(1, response.summary().slaBreached());
        assertEquals(1, response.summary().unassigned());
        assertEquals(1, response.summary().critical());
        assertEquals(breached.getId(), response.priorities().getFirst().ticketId());
        assertEquals(risk.getId(), response.priorities().get(1).ticketId());
        assertEquals("BREACHED", response.priorities().getFirst().slaState());
        assertTrue(response.priorities().getFirst().reason().contains("sem responsável"));
    }

    @Test void generatesReferencedActionsWithoutHistoricalEvidence() {
        Ticket current = ticket("Unavailable payment", TicketPriority.HIGH, true);
        stubIncident(List.of(current));
        when(similarityService.findSimilarTickets(eq(tenantId), anyString(), anyString())).thenReturn(List.of());
        when(aiProvider.generate(anyString())).thenReturn(result(current.getId()));
        IncidentContainmentResponse response = service.generate(incidentId, tenantId, userId, true);
        assertEquals("READY", response.analysisStatus());
        assertEquals("NONE", response.historicalEvidenceStatus());
        assertEquals(current.getId(), response.recommendations().getFirst().evidence().getFirst().ticketId());
        verify(analysisRepository).save(any(IncidentContainmentAnalysis.class));
    }

    @Test void aiFailureKeepsDeterministicData() {
        Ticket current = ticket("Unavailable payment", TicketPriority.HIGH, true);
        stubIncident(List.of(current));
        when(similarityService.findSimilarTickets(eq(tenantId), anyString(), anyString())).thenReturn(List.of());
        when(aiProvider.generate(anyString())).thenThrow(new AiProviderTransientException("timeout", new RuntimeException()));
        IncidentContainmentResponse response = service.generate(incidentId, tenantId, userId, true);
        assertEquals("UNAVAILABLE", response.analysisStatus());
        assertEquals(1, response.summary().relatedTickets());
        assertEquals(1, response.priorities().size());
        verify(analysisRepository, never()).save(any());
    }

    @Test void rejectsInventedAndInaccessibleHistoricalReferences() {
        Ticket current = ticket("Unavailable payment", TicketPriority.HIGH, true);
        stubIncident(List.of(current));
        UUID invented = UUID.randomUUID();
        when(similarityService.findSimilarTickets(eq(tenantId), anyString(), anyString())).thenReturn(List.of());
        when(aiProvider.generate(anyString())).thenReturn(new IncidentContainmentAiResult(List.of(
                new IncidentContainmentAiResult.Action("Verificar integração", "Inspecionar sintomas", "Relatos similares",
                        "Causa ainda não confirmada", List.of(current.getId(), invented)))));
        IncidentContainmentResponse response = service.generate(incidentId, tenantId, userId, false);
        assertEquals("UNAVAILABLE", response.analysisStatus());
        assertTrue(response.recommendations().isEmpty());
        verify(aiProvider, times(2)).generate(anyString());
        verify(analysisRepository, never()).save(any());
    }

    @Test void retriesOneInvalidModelActionAndAcceptsGroundedInvestigation() {
        Ticket current = ticket("Unavailable payment", TicketPriority.HIGH, true);
        stubIncident(List.of(current));
        when(similarityService.findSimilarTickets(eq(tenantId), anyString(), anyString())).thenReturn(List.of());
        IncidentContainmentAiResult invalid = new IncidentContainmentAiResult(List.of(
                new IncidentContainmentAiResult.Action("Excluir dados", "Apagar registros", "Suposta solução",
                        "", List.of(current.getId()))));
        IncidentContainmentAiResult valid = new IncidentContainmentAiResult(List.of(
                new IncidentContainmentAiResult.Action("Falhas de pagamento", "Verificar os registros de erro",
                        "O caso anterior mencionou reiniciar o serviço, mas ainda é preciso investigar.",
                        "", List.of(current.getId()))));
        when(aiProvider.generate(anyString())).thenReturn(invalid, valid);
        IncidentContainmentResponse response = service.generate(incidentId, tenantId, userId, true);
        assertEquals("READY", response.analysisStatus());
        assertEquals("Causa ainda não confirmada.", response.recommendations().getFirst().uncertainty());
        verify(aiProvider, times(2)).generate(anyString());
    }

    @Test void excludesHistoricalTicketThatAgentCannotOpen() {
        Ticket current = ticket("Unavailable payment", TicketPriority.HIGH, true);
        stubIncident(List.of(current));
        SimilarTicketProjection historical = mock(SimilarTicketProjection.class);
        UUID historicalId = UUID.randomUUID();
        when(historical.getTicketId()).thenReturn(historicalId);
        when(historical.getResolutionDescription()).thenReturn("Prior resolution");
        when(similarityService.findSimilarTickets(eq(tenantId), anyString(), anyString())).thenReturn(List.of(historical));
        when(ticketRepository.findAgentAccessibleById(historicalId, tenantId, userId)).thenReturn(Optional.empty());
        when(aiProvider.generate(anyString())).thenReturn(result(current.getId()));
        IncidentContainmentResponse response = service.generate(incidentId, tenantId, userId, false);
        assertEquals("NONE", response.historicalEvidenceStatus());
        ArgumentCaptor<String> context = ArgumentCaptor.forClass(String.class);
        verify(aiProvider).generate(context.capture());
        assertFalse(context.getValue().contains(historicalId.toString()));
    }

    @Test void includesAuthorizedHistoricalSolutionAsTraceableEvidence() {
        Ticket current = ticket("Unavailable payment", TicketPriority.HIGH, true);
        Ticket historicalTicket = ticket("Prior failure", TicketPriority.MEDIUM, true);
        historicalTicket.resolve("Checked the payment gateway connection");
        stubIncident(List.of(current));
        SimilarTicketProjection historical = mock(SimilarTicketProjection.class);
        when(historical.getTicketId()).thenReturn(historicalTicket.getId());
        when(historical.getTitle()).thenReturn(historicalTicket.getTitle());
        when(historical.getDescription()).thenReturn(historicalTicket.getDescription());
        when(historical.getResolutionDescription()).thenReturn(historicalTicket.getResolutionDescription());
        when(historical.getSimilarity()).thenReturn(.87);
        when(similarityService.findSimilarTickets(eq(tenantId), anyString(), anyString())).thenReturn(List.of(historical));
        when(ticketRepository.findByIdAndTenantId(historicalTicket.getId(), tenantId)).thenReturn(Optional.of(historicalTicket));
        when(aiProvider.generate(anyString())).thenReturn(new IncidentContainmentAiResult(List.of(
                new IncidentContainmentAiResult.Action("Verificar gateway", "Inspecionar a conexão", "Caso anterior semelhante",
                        "Causa ainda não confirmada", List.of(current.getId(), historicalTicket.getId())))));
        IncidentContainmentResponse response = service.generate(incidentId, tenantId, userId, true);
        assertEquals("FOUND", response.historicalEvidenceStatus());
        assertEquals("HISTORICAL_SOLUTION", response.recommendations().getFirst().evidence().get(1).kind());
        ArgumentCaptor<String> context = ArgumentCaptor.forClass(String.class);
        verify(aiProvider).generate(context.capture());
        assertTrue(context.getValue().contains("Checked the payment gateway connection"));
    }

    @Test void reusesCachedResultWhenContextIsUnchanged() {
        Ticket current = ticket("Unavailable payment", TicketPriority.HIGH, true);
        stubIncident(List.of(current));
        when(similarityService.findSimilarTickets(eq(tenantId), anyString(), anyString())).thenReturn(List.of());
        when(aiProvider.generate(anyString())).thenReturn(result(current.getId()));
        ArgumentCaptor<IncidentContainmentAnalysis> saved = ArgumentCaptor.forClass(IncidentContainmentAnalysis.class);
        service.generate(incidentId, tenantId, userId, true);
        verify(analysisRepository).save(saved.capture());
        when(analysisRepository.findByTenantIdAndIncidentIdAndUserId(tenantId, incidentId, userId))
                .thenReturn(Optional.of(saved.getValue()));
        IncidentContainmentResponse reused = service.generate(incidentId, tenantId, userId, true);
        assertEquals("READY", reused.analysisStatus());
        verify(aiProvider, times(1)).generate(anyString());
    }

    @Test void expiresCachedRecommendationsWhileKeepingCurrentPriorities() {
        Ticket current = ticket("Unavailable payment", TicketPriority.HIGH, true);
        stubIncident(List.of(current));
        when(similarityService.findSimilarTickets(eq(tenantId), anyString(), anyString())).thenReturn(List.of());
        when(aiProvider.generate(anyString())).thenReturn(result(current.getId()));
        ArgumentCaptor<IncidentContainmentAnalysis> saved = ArgumentCaptor.forClass(IncidentContainmentAnalysis.class);
        service.generate(incidentId, tenantId, userId, true);
        verify(analysisRepository).save(saved.capture());
        IncidentContainmentAnalysis analysis = saved.getValue();
        analysis.update(analysis.getContextHash(), analysis.getResultJson(), Instant.now().minus(31, ChronoUnit.MINUTES));
        when(analysisRepository.findByTenantIdAndIncidentIdAndUserId(tenantId, incidentId, userId))
                .thenReturn(Optional.of(analysis));
        IncidentContainmentResponse response = service.get(incidentId, tenantId, userId, true);
        assertEquals("STALE", response.analysisStatus());
        assertEquals(1, response.priorities().size());
        assertTrue(response.recommendations().isEmpty());
    }

    @Test void missingOrInaccessibleIncidentStopsBeforeTicketOrAiReads() {
        when(incidentService.find(incidentId, tenantId, userId, false)).thenThrow(new AccessDeniedException("denied"));
        assertThrows(AccessDeniedException.class, () -> service.get(incidentId, tenantId, userId, false));
        when(incidentService.find(incidentId, tenantId, userId, true)).thenThrow(new IncidentNotFoundException());
        assertThrows(IncidentNotFoundException.class, () -> service.get(incidentId, tenantId, userId, true));
        verifyNoInteractions(ticketRepository, similarityService, aiProvider);
    }

    private IncidentContainmentAiResult result(UUID id) {
        return new IncidentContainmentAiResult(List.of(new IncidentContainmentAiResult.Action(
                "Verificar integração", "Inspecionar os sintomas", "O ticket relata falha de pagamento",
                "Causa ainda não confirmada", List.of(id))));
    }
    private Ticket ticket(String title, TicketPriority priority, boolean assigned) {
        User requester = new User(tenant, "Requester", UUID.randomUUID() + "@example.test", "hash", UserStatus.ACTIVE);
        ReflectionTestUtils.setField(requester, "id", UUID.randomUUID());
        Ticket ticket = new Ticket(requester, title, "Payment failure", TicketType.INCIDENT, priority);
        ReflectionTestUtils.setField(ticket, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(ticket, "createdAt", Instant.now());
        ReflectionTestUtils.setField(ticket, "updatedAt", Instant.now());
        if (assigned) ReflectionTestUtils.setField(ticket, "assignedUser", requester);
        return ticket;
    }
    private void stubIncident(List<Ticket> tickets) {
        List<IncidentTicketResponse> links = tickets.stream().map(t -> new IncidentTicketResponse(t.getId(), t.getTitle(),
                t.getPriority(), t.getStatus(), null, null, IncidentAssociationSource.MANUAL, null,
                t.getCreatedAt(), Instant.now())).toList();
        lenient().when(incidentService.find(incidentId, tenantId, userId, true)).thenReturn(new IncidentResponse(incidentId,
                "INC-TEST", "Payment incident", "Payment processing unavailable", IncidentStatus.INVESTIGATING,
                IncidentSeverity.HIGH, null, null, null, links.size(), links, Instant.now(), Instant.now(),
                null, null, null, null));
        lenient().when(incidentService.find(incidentId, tenantId, userId, false)).thenReturn(new IncidentResponse(incidentId,
                "INC-TEST", "Payment incident", "Payment processing unavailable", IncidentStatus.INVESTIGATING,
                IncidentSeverity.HIGH, null, null, null, links.size(), links, Instant.now(), Instant.now(),
                null, null, null, null));
        if (!tickets.isEmpty()) when(ticketRepository.findByTenantIdAndIdIn(eq(tenantId), anyList())).thenReturn(tickets);
    }
}
