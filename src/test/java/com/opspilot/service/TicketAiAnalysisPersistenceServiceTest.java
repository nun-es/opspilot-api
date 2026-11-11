package com.opspilot.service;

import com.opspilot.dto.ai.TicketAiResult;
import com.opspilot.dto.response.TicketAiAnalysisResponse;
import com.opspilot.enums.AiAnalysisStatus;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.exception.TicketAiAnalysisInProgressException;
import com.opspilot.mapper.TicketAiAnalysisMapper;
import com.opspilot.model.ManagedService;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketAiAnalysis;
import com.opspilot.model.User;
import com.opspilot.repository.TeamRepository;
import com.opspilot.repository.TicketAiAnalysisRepository;
import com.opspilot.repository.TicketRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketAiAnalysisPersistenceServiceTest {

    private static final String MODEL = "qwen2.5:3b";

    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private TicketAiAnalysisRepository analysisRepository;
    @Mock
    private TicketAiAnalysisMapper mapper;
    @Mock
    private TeamRepository teamRepository;

    private TicketAiAnalysisPersistenceService service;

    @BeforeEach
    void setUp() {
        service = new TicketAiAnalysisPersistenceService(
                ticketRepository,
                analysisRepository,
                mapper,
                teamRepository,
                MODEL,
                Duration.ofMinutes(6)
        );
    }

    @Test
    void shouldPersistPendingBeforeExternalAiCall() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = ticket(tenantId, ticketId);
        when(ticketRepository.findForAiAnalysisByIdAndTenant_Id(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(analysisRepository.findForProcessing(ticketId, tenantId))
                .thenReturn(Optional.empty());
        when(teamRepository.findAllByTenantId(tenantId)).thenReturn(List.of());

        TicketAiAnalysisPersistenceService.Preparation preparation =
                service.prepare(ticketId, tenantId);

        assertTrue(preparation.shouldProcess());
        ArgumentCaptor<TicketAiAnalysis> captor = ArgumentCaptor.forClass(
                TicketAiAnalysis.class
        );
        verify(analysisRepository).saveAndFlush(captor.capture());
        assertEquals(AiAnalysisStatus.PENDING, captor.getValue().getStatus());
        assertEquals(MODEL, captor.getValue().getModelName());
        assertEquals(
                preparation.processingToken(),
                captor.getValue().getProcessingToken()
        );
    }

    @Test
    void shouldCompletePendingAnalysis() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        TicketAiAnalysis analysis = new TicketAiAnalysis(
                ticket(tenantId, ticketId),
                MODEL
        );
        UUID processingToken = UUID.randomUUID();
        analysis.claimProcessing(
                processingToken,
                Instant.now().plusSeconds(60)
        );
        TicketAiResult result = new TicketAiResult(
                TicketPriority.CRITICAL,
                TicketType.INCIDENT,
                null,
                List.of("Inspect logs"),
                "Summary",
                "Reason"
        );
        TicketAiAnalysisResponse expected = org.mockito.Mockito.mock(
                TicketAiAnalysisResponse.class
        );
        when(analysisRepository.findForProcessing(ticketId, tenantId))
                .thenReturn(Optional.of(analysis));
        when(mapper.toResponse(analysis)).thenReturn(expected);

        UUID sourceId = UUID.randomUUID();
        TicketAiAnalysisResponse actual = service.complete(
                ticketId,
                tenantId,
                result,
                List.of(sourceId),
                processingToken
        );

        assertSame(expected, actual);
        assertEquals(AiAnalysisStatus.COMPLETED, analysis.getStatus());
        assertEquals(result.suggestedActions(), analysis.getSuggestedActions());
        assertEquals(java.util.Set.of(sourceId), analysis.getReferencedTicketIds());
        assertEquals(null, analysis.getProcessingToken());
        verify(analysisRepository).saveAndFlush(analysis);
    }

    @Test
    void shouldLeaveCompletedAnalysisUntouchedOnDuplicateMessage() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = ticket(tenantId, ticketId);
        TicketAiAnalysis analysis = new TicketAiAnalysis(ticket, MODEL);
        analysis.complete(
                TicketPriority.HIGH,
                TicketType.PROBLEM,
                null,
                "Existing summary",
                "Existing reason",
                List.of("Existing action")
        );
        analysis.accept();
        TicketAiAnalysisResponse expected = org.mockito.Mockito.mock(
                TicketAiAnalysisResponse.class
        );
        when(ticketRepository.findForAiAnalysisByIdAndTenant_Id(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(analysisRepository.findForProcessing(ticketId, tenantId))
                .thenReturn(Optional.of(analysis));
        when(mapper.toResponse(analysis)).thenReturn(expected);

        TicketAiAnalysisPersistenceService.Preparation preparation =
                service.prepare(ticketId, tenantId);

        assertFalse(preparation.shouldProcess());
        assertSame(expected, preparation.completedResponse());
        assertEquals("Existing summary", analysis.getSummary());
        verify(analysisRepository, never()).saveAndFlush(analysis);
        verify(teamRepository, never()).findAllByTenantId(tenantId);
    }

    @Test
    void shouldMarkPendingAnalysisFailedAfterRetriesAreExhausted() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        TicketAiAnalysis analysis = new TicketAiAnalysis(
                ticket(tenantId, ticketId),
                MODEL
        );
        when(analysisRepository.findForProcessing(ticketId, tenantId))
                .thenReturn(Optional.of(analysis));

        service.markFailed(ticketId, tenantId);

        assertEquals(AiAnalysisStatus.FAILED, analysis.getStatus());
        verify(analysisRepository).saveAndFlush(analysis);
    }

    @Test
    void shouldRejectConcurrentProcessingWhileLeaseIsActive() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = ticket(tenantId, ticketId);
        TicketAiAnalysis analysis = new TicketAiAnalysis(ticket, MODEL);
        analysis.claimProcessing(
                UUID.randomUUID(),
                Instant.now().plusSeconds(60)
        );
        when(ticketRepository.findForAiAnalysisByIdAndTenant_Id(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(analysisRepository.findForProcessing(ticketId, tenantId))
                .thenReturn(Optional.of(analysis));

        assertThrows(
                TicketAiAnalysisInProgressException.class,
                () -> service.prepare(ticketId, tenantId)
        );

        verify(teamRepository, never()).findAllByTenantId(tenantId);
    }

    @Test
    void shouldNotLetStaleWorkerCompleteAnotherWorkersClaim() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID currentToken = UUID.randomUUID();
        TicketAiAnalysis analysis = new TicketAiAnalysis(
                ticket(tenantId, ticketId),
                MODEL
        );
        analysis.claimProcessing(
                currentToken,
                Instant.now().plusSeconds(60)
        );
        when(analysisRepository.findForProcessing(ticketId, tenantId))
                .thenReturn(Optional.of(analysis));

        assertThrows(
                TicketAiAnalysisInProgressException.class,
                () -> service.complete(
                        ticketId,
                        tenantId,
                        new TicketAiResult(
                                TicketPriority.HIGH,
                                TicketType.INCIDENT,
                                null,
                                List.of("Inspect logs"),
                                "Summary",
                                "Reason"
                        ),
                        List.of(),
                        UUID.randomUUID()
                )
        );

        assertEquals(currentToken, analysis.getProcessingToken());
    }

    @Test
    void shouldRecoverProcessingAfterAbandonedLeaseExpires() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID expiredToken = UUID.randomUUID();
        Ticket ticket = ticket(tenantId, ticketId);
        TicketAiAnalysis analysis = new TicketAiAnalysis(ticket, MODEL);
        analysis.claimProcessing(
                expiredToken,
                Instant.now().minusSeconds(1)
        );
        when(ticketRepository.findForAiAnalysisByIdAndTenant_Id(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(analysisRepository.findForProcessing(ticketId, tenantId))
                .thenReturn(Optional.of(analysis));
        when(teamRepository.findAllByTenantId(tenantId)).thenReturn(List.of());

        TicketAiAnalysisPersistenceService.Preparation preparation =
                service.prepare(ticketId, tenantId);

        assertTrue(preparation.shouldProcess());
        assertEquals(preparation.processingToken(), analysis.getProcessingToken());
        assertFalse(expiredToken.equals(preparation.processingToken()));
        verify(analysisRepository).saveAndFlush(analysis);
    }


    @Test
    void staleWorkerCannotFailOrReleaseAnotherClaim() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID current = UUID.randomUUID();
        TicketAiAnalysis analysis = new TicketAiAnalysis(ticket(tenantId, ticketId), MODEL);
        analysis.claimProcessing(current, Instant.now().plusSeconds(60));
        when(analysisRepository.findForProcessing(ticketId, tenantId)).thenReturn(Optional.of(analysis));
        service.markFailedForClaim(ticketId, tenantId, UUID.randomUUID());
        service.releaseClaim(ticketId, tenantId, UUID.randomUUID());
        service.markFailed(ticketId, tenantId);
        assertEquals(current, analysis.getProcessingToken());
        assertEquals(AiAnalysisStatus.PENDING, analysis.getStatus());
        verify(analysisRepository, never()).saveAndFlush(analysis);
    }

    @Test
    void ownerCanFailItsOwnClaim() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID token = UUID.randomUUID();
        TicketAiAnalysis analysis = new TicketAiAnalysis(ticket(tenantId, ticketId), MODEL);
        analysis.claimProcessing(token, Instant.now().plusSeconds(60));
        when(analysisRepository.findForProcessing(ticketId, tenantId)).thenReturn(Optional.of(analysis));
        service.markFailedForClaim(ticketId, tenantId, token);
        assertEquals(AiAnalysisStatus.FAILED, analysis.getStatus());
        assertEquals(null, analysis.getProcessingToken());
    }

    @Test
    void terminalDecisionCanFailAnExpiredClaim() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        TicketAiAnalysis analysis = new TicketAiAnalysis(ticket(tenantId, ticketId), MODEL);
        analysis.claimProcessing(UUID.randomUUID(), Instant.now().minusSeconds(1));
        when(analysisRepository.findForProcessing(ticketId, tenantId)).thenReturn(Optional.of(analysis));
        service.markFailed(ticketId, tenantId);
        assertEquals(AiAnalysisStatus.FAILED, analysis.getStatus());
        assertEquals(null, analysis.getProcessingToken());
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
        ManagedService service = new ManagedService(tenant, "Payments", null);
        ReflectionTestUtils.setField(service, "id", UUID.randomUUID());
        Ticket ticket = new Ticket(
                requester,
                "Payment unavailable",
                "Customers receive error 500",
                TicketType.INCIDENT,
                TicketPriority.HIGH
        );
        ReflectionTestUtils.setField(ticket, "id", ticketId);
        ticket.relateTo(service);
        return ticket;
    }
}
