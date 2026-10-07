package com.opspilot.service;

import com.opspilot.ai.AiProvider;
import com.opspilot.dto.ai.TicketAiResult;
import com.opspilot.dto.response.TicketAiAnalysisResponse;
import com.opspilot.enums.AiAnalysisStatus;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.exception.TicketAiAnalysisNotFoundException;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.mapper.TicketAiAnalysisMapper;
import com.opspilot.model.ManagedService;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketAiAnalysis;
import com.opspilot.model.User;
import com.opspilot.repository.TicketAiAnalysisRepository;
import com.opspilot.repository.TicketRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketAiServiceTest {

    private static final String MODEL = "qwen2.5:3b";

    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private TicketAiAnalysisRepository analysisRepository;
    @Mock
    private TicketAiAnalysisMapper mapper;
    @Mock
    private AiProvider aiProvider;

    private TicketAiService service;

    @BeforeEach
    void setUp() {
        service = new TicketAiService(
                ticketRepository,
                analysisRepository,
                mapper,
                aiProvider,
                MODEL
        );
    }

    @Test
    void shouldCreateAndCompleteAnalysisForTenantTicket() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = ticket(tenantId, ticketId);
        TicketAiResult result = new TicketAiResult(
                TicketPriority.CRITICAL,
                TicketType.INCIDENT,
                "Payments unavailable",
                "Production outage"
        );
        TicketAiAnalysisResponse expected = response(ticketId, AiAnalysisStatus.COMPLETED);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(analysisRepository.findByTicketIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.empty());
        when(aiProvider.analyzeTicket(
                ticket.getTitle(), ticket.getDescription(), ticket.getService().getName()
        )).thenReturn(result);
        when(mapper.toResponse(any(TicketAiAnalysis.class))).thenReturn(expected);

        TicketAiAnalysisResponse actual = service.analyze(ticketId, tenantId);

        assertSame(expected, actual);
        ArgumentCaptor<TicketAiAnalysis> captor = ArgumentCaptor.forClass(
                TicketAiAnalysis.class
        );
        verify(analysisRepository).save(captor.capture());
        TicketAiAnalysis analysis = captor.getValue();
        assertSame(ticket, analysis.getTicket());
        assertEquals(MODEL, analysis.getModelName());
        assertEquals(AiAnalysisStatus.COMPLETED, analysis.getStatus());
        assertEquals(TicketPriority.CRITICAL, analysis.getSuggestedPriority());
        assertEquals(TicketType.INCIDENT, analysis.getSuggestedType());
        assertEquals("Payments unavailable", analysis.getSummary());
        assertEquals("Production outage", analysis.getReason());
    }

    @Test
    void shouldResetExistingAnalysisBeforeRetrying() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = ticket(tenantId, ticketId);
        TicketAiAnalysis analysis = new TicketAiAnalysis(ticket, "old-model");
        ReflectionTestUtils.setField(analysis, "id", UUID.randomUUID());
        analysis.complete(
                TicketPriority.LOW,
                TicketType.QUESTION,
                "Old summary",
                "Old reason"
        );
        TicketAiAnalysisResponse expected = response(ticketId, AiAnalysisStatus.COMPLETED);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(analysisRepository.findByTicketIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(analysis));
        when(aiProvider.analyzeTicket(any(), any(), any())).thenReturn(new TicketAiResult(
                TicketPriority.HIGH,
                TicketType.PROBLEM,
                "New summary",
                "New reason"
        ));
        when(mapper.toResponse(analysis)).thenReturn(expected);

        TicketAiAnalysisResponse actual = service.analyze(ticketId, tenantId);

        assertSame(expected, actual);
        verify(analysisRepository).save(analysis);
        assertEquals(MODEL, analysis.getModelName());
        assertEquals(AiAnalysisStatus.COMPLETED, analysis.getStatus());
        assertEquals(TicketPriority.HIGH, analysis.getSuggestedPriority());
        assertEquals(TicketType.PROBLEM, analysis.getSuggestedType());
        assertEquals("New summary", analysis.getSummary());
        assertEquals("New reason", analysis.getReason());
    }

    @Test
    void shouldPersistFailedStatusWhenProviderFails() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = ticket(tenantId, ticketId);
        TicketAiAnalysisResponse expected = response(ticketId, AiAnalysisStatus.FAILED);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(analysisRepository.findByTicketIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.empty());
        when(aiProvider.analyzeTicket(any(), any(), any()))
                .thenThrow(new IllegalStateException("Ollama unavailable"));
        when(mapper.toResponse(any(TicketAiAnalysis.class))).thenReturn(expected);

        TicketAiAnalysisResponse actual = service.analyze(ticketId, tenantId);

        assertSame(expected, actual);
        ArgumentCaptor<TicketAiAnalysis> captor = ArgumentCaptor.forClass(
                TicketAiAnalysis.class
        );
        verify(analysisRepository).save(captor.capture());
        TicketAiAnalysis analysis = captor.getValue();
        assertEquals(AiAnalysisStatus.FAILED, analysis.getStatus());
        assertNull(analysis.getSuggestedPriority());
        assertNull(analysis.getSuggestedType());
        assertNull(analysis.getSummary());
        assertNull(analysis.getReason());
    }

    @Test
    void shouldRejectAnalysisForTicketOutsideTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.empty());

        assertThrows(
                TicketNotFoundException.class,
                () -> service.analyze(ticketId, tenantId)
        );

        verify(analysisRepository, never()).save(any());
        verifyNoInteractions(aiProvider, mapper);
    }

    @Test
    void shouldFindAnalysisByTicketAndTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        TicketAiAnalysis analysis = new TicketAiAnalysis(ticket(tenantId, ticketId), MODEL);
        TicketAiAnalysisResponse expected = response(ticketId, AiAnalysisStatus.PENDING);
        when(analysisRepository.findByTicketIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(analysis));
        when(mapper.toResponse(analysis)).thenReturn(expected);

        TicketAiAnalysisResponse actual = service.findByTicket(ticketId, tenantId);

        assertSame(expected, actual);
    }

    @Test
    void shouldRejectMissingAnalysisInsideTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        when(analysisRepository.findByTicketIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.empty());

        assertThrows(
                TicketAiAnalysisNotFoundException.class,
                () -> service.findByTicket(ticketId, tenantId)
        );

        verifyNoInteractions(mapper);
    }

    private Ticket ticket(UUID tenantId, UUID ticketId) {
        Tenant tenant = new Tenant("Tenant", "tenant-" + tenantId);
        ReflectionTestUtils.setField(tenant, "id", tenantId);
        User requester = new User(
                tenant,
                "Requester",
                "requester-" + ticketId + "@example.com",
                "password-hash",
                UserStatus.ACTIVE
        );
        ReflectionTestUtils.setField(requester, "id", UUID.randomUUID());
        ManagedService managedService = new ManagedService(
                tenant,
                "Payments",
                null
        );
        ReflectionTestUtils.setField(managedService, "id", UUID.randomUUID());
        Ticket ticket = new Ticket(
                requester,
                "Payment unavailable",
                "Customers receive error 500",
                TicketType.INCIDENT,
                TicketPriority.HIGH
        );
        ReflectionTestUtils.setField(ticket, "id", ticketId);
        ticket.relateTo(managedService);
        return ticket;
    }

    private TicketAiAnalysisResponse response(
            UUID ticketId,
            AiAnalysisStatus status
    ) {
        return new TicketAiAnalysisResponse(
                UUID.randomUUID(),
                ticketId,
                null,
                null,
                null,
                null,
                status,
                MODEL,
                Instant.now(),
                Instant.now()
        );
    }
}
