package com.opspilot.service;

import com.opspilot.ai.AiProvider;
import com.opspilot.dto.ai.AiTeamOption;
import com.opspilot.dto.ai.SimilarTicketContext;
import com.opspilot.repository.SimilarTicketProjection;
import com.opspilot.dto.ai.TicketAiResult;
import com.opspilot.dto.response.TicketAiAnalysisResponse;
import com.opspilot.dto.response.TicketResponse;
import com.opspilot.enums.AiAnalysisStatus;
import com.opspilot.enums.AiReviewStatus;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketStatus;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.exception.InvalidAiAnalysisStateException;
import com.opspilot.exception.TicketAiAnalysisNotFoundException;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.mapper.TicketAiAnalysisMapper;
import com.opspilot.model.ManagedService;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketAiAnalysis;
import com.opspilot.model.User;
import com.opspilot.repository.TicketAiAnalysisRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketAiServiceTest {

    private static final String MODEL = "qwen2.5:3b";

    @Mock
    private TicketAiAnalysisRepository analysisRepository;
    @Mock
    private TicketAiAnalysisMapper mapper;
    @Mock
    private AiProvider aiProvider;
    @Mock
    private TicketService ticketService;
    @Mock
    private TicketAiAnalysisPersistenceService persistenceService;
    @Mock
    private TicketSimilarityService ticketSimilarityService;

    private TicketAiService service;

    @BeforeEach
    void setUp() {
        service = new TicketAiService(
                analysisRepository,
                mapper,
                aiProvider,
                ticketService,
                persistenceService,
                ticketSimilarityService
        );
    }

    @Test
    void shouldCreateAndCompleteAnalysisForTenantTicket() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = ticket(tenantId, ticketId);
        List<String> suggestedActions = List.of(
                "Check the payment service health",
                "Inspect recent error logs",
                "Verify upstream dependencies"
        );
        TicketAiResult result = new TicketAiResult(
                TicketPriority.CRITICAL,
                TicketType.INCIDENT,
                null,
                suggestedActions,
                "Payments unavailable",
                "Production outage"
        );
        TicketAiAnalysisResponse expected = response(ticketId, AiAnalysisStatus.COMPLETED);
        TicketAiAnalysisPersistenceService.Work work = work(ticket, List.of());
        when(persistenceService.prepare(ticketId, tenantId)).thenReturn(
                TicketAiAnalysisPersistenceService.Preparation.process(work)
        );
        when(aiProvider.analyzeTicket(
                ticket.getTitle(), ticket.getDescription(), ticket.getService().getName(), List.of(), List.of()
        )).thenReturn(result);
        when(persistenceService.complete(
                eq(ticketId),
                eq(tenantId),
                eq(result),
                eq(List.of()),
                any(UUID.class)
        ))
                .thenReturn(expected);

        TicketAiAnalysisResponse actual = service.analyze(ticketId, tenantId);

        assertSame(expected, actual);
        verify(persistenceService).complete(
                eq(ticketId),
                eq(tenantId),
                eq(result),
                eq(List.of()),
                any(UUID.class)
        );
    }

    @Test
    void shouldPassRetrievedResolutionToAiAndPersistItsTicketId() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        Ticket ticket = ticket(tenantId, ticketId);
        SimilarTicketProjection match = org.mockito.Mockito.mock(SimilarTicketProjection.class);
        when(match.getTicketId()).thenReturn(sourceId);
        when(match.getTitle()).thenReturn("Similar failure");
        when(match.getDescription()).thenReturn("HTTP 500");
        when(match.getResolutionDescription()).thenReturn("Restarted worker");
        when(match.getSimilarity()).thenReturn(0.91);
        when(ticketSimilarityService.findSimilarTickets(tenantId, ticket.getTitle(), ticket.getDescription()))
                .thenReturn(List.of(match));
        when(persistenceService.prepare(ticketId, tenantId)).thenReturn(
                TicketAiAnalysisPersistenceService.Preparation.process(work(ticket, List.of())));
        TicketAiResult result = new TicketAiResult(TicketPriority.HIGH, TicketType.INCIDENT,
                null, List.of("Inspect logs"), "Summary", "Reason");
        SimilarTicketContext context = new SimilarTicketContext(sourceId, "Similar failure",
                "HTTP 500", "Restarted worker", 0.91);
        when(aiProvider.analyzeTicket(ticket.getTitle(), ticket.getDescription(),
                ticket.getService().getName(), List.of(), List.of(context))).thenReturn(result);
        TicketAiAnalysisResponse expected = response(ticketId, AiAnalysisStatus.COMPLETED);
        when(persistenceService.complete(
                eq(ticketId),
                eq(tenantId),
                eq(result),
                eq(List.of(sourceId)),
                any(UUID.class)
        ))
                .thenReturn(expected);

        assertSame(expected, service.analyze(ticketId, tenantId));
        verify(persistenceService).complete(
                eq(ticketId),
                eq(tenantId),
                eq(result),
                eq(List.of(sourceId)),
                any(UUID.class)
        );
    }

    @Test
    void shouldSkipDuplicateMessageForCompletedAnalysis() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        TicketAiAnalysisResponse expected = response(ticketId, AiAnalysisStatus.COMPLETED);
        when(persistenceService.prepare(ticketId, tenantId)).thenReturn(
                TicketAiAnalysisPersistenceService.Preparation.skip(expected)
        );

        TicketAiAnalysisResponse actual = service.analyze(ticketId, tenantId);

        assertSame(expected, actual);
        verifyNoInteractions(aiProvider);
        verify(persistenceService, never()).complete(
                any(), any(), any(), any(), any()
        );
    }

    @Test
    void shouldPropagateTemporaryProviderFailureWithoutCompletingAnalysis() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = ticket(tenantId, ticketId);
        when(persistenceService.prepare(ticketId, tenantId)).thenReturn(
                TicketAiAnalysisPersistenceService.Preparation.process(
                        work(ticket, List.of())
                )
        );
        when(aiProvider.analyzeTicket(any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("Ollama unavailable"));

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> service.analyze(ticketId, tenantId)
        );

        assertEquals("Ollama unavailable", exception.getMessage());
        verify(persistenceService, never()).complete(
                any(), any(), any(), any(), any()
        );
        verify(persistenceService).releaseClaim(
                eq(ticketId),
                eq(tenantId),
                any(UUID.class)
        );
        verify(persistenceService, never()).markFailed(any(), any());
    }

    @Test
    void shouldSendAvailableTeamsAndStoreValidTeamSuggestion() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        Ticket ticket = ticket(tenantId, ticketId);
        List<AiTeamOption> expectedTeamOptions = List.of(
                new AiTeamOption(teamId, "Platform Team")
        );
        TicketAiAnalysisResponse expected = response(
                ticketId,
                AiAnalysisStatus.COMPLETED
        );
        TicketAiResult result = new TicketAiResult(
                TicketPriority.CRITICAL,
                TicketType.INCIDENT,
                teamId,
                List.of("Inspect payment service logs"),
                "Payments unavailable",
                "Platform team owns the affected service"
        );
        when(persistenceService.prepare(ticketId, tenantId)).thenReturn(
                TicketAiAnalysisPersistenceService.Preparation.process(
                        work(ticket, expectedTeamOptions)
                )
        );
        when(aiProvider.analyzeTicket(
                ticket.getTitle(),
                ticket.getDescription(),
                ticket.getService().getName(),
                expectedTeamOptions, List.of()
        )).thenReturn(result);
        when(persistenceService.complete(
                eq(ticketId),
                eq(tenantId),
                eq(result),
                eq(List.of()),
                any(UUID.class)
        ))
                .thenReturn(expected);

        TicketAiAnalysisResponse actual = service.analyze(ticketId, tenantId);

        assertSame(expected, actual);
        verify(aiProvider).analyzeTicket(
                ticket.getTitle(),
                ticket.getDescription(),
                ticket.getService().getName(),
                expectedTeamOptions, List.of()
        );
    }

    @Test
    void shouldFailAnalysisWhenAiSuggestsTeamOutsideTenantOptions() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID availableTeamId = UUID.randomUUID();
        UUID invalidTeamId = UUID.randomUUID();
        Ticket ticket = ticket(tenantId, ticketId);
        List<AiTeamOption> teams = List.of(
                new AiTeamOption(availableTeamId, "Platform Team")
        );
        when(persistenceService.prepare(ticketId, tenantId)).thenReturn(
                TicketAiAnalysisPersistenceService.Preparation.process(
                        work(ticket, teams)
                )
        );
        when(aiProvider.analyzeTicket(any(), any(), any(), any(), any())).thenReturn(
                new TicketAiResult(
                        TicketPriority.CRITICAL,
                        TicketType.INCIDENT,
                        invalidTeamId,
                        List.of("Inspect payment service logs"),
                        "Payments unavailable",
                        "Invalid team suggestion"
                )
        );

        assertThrows(
                com.opspilot.exception.AiProviderPermanentException.class,
                () -> service.analyze(ticketId, tenantId)
        );
        verify(persistenceService, never()).complete(
                any(), any(), any(), any(), any()
        );
    }

    @Test
    void shouldRejectAnalysisForTicketOutsideTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        when(persistenceService.prepare(ticketId, tenantId))
                .thenThrow(new TicketNotFoundException());

        assertThrows(
                TicketNotFoundException.class,
                () -> service.analyze(ticketId, tenantId)
        );

        verifyNoInteractions(aiProvider);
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

    @Test
    void shouldAcceptSuggestionAndApplyPriorityTypeAndTeam() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        TicketAiAnalysis analysis = completedAnalysis(tenantId, ticketId, teamId);
        TicketResponse typeResponse = ticketResponse(
                ticketId,
                null,
                TicketPriority.CRITICAL,
                TicketType.INCIDENT
        );
        TicketResponse teamResponse = ticketResponse(
                ticketId,
                teamId,
                TicketPriority.CRITICAL,
                TicketType.INCIDENT
        );
        when(analysisRepository.findByTicketIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(analysis));
        when(ticketService.changeType(
                ticketId, tenantId, userId, TicketType.INCIDENT
        )).thenReturn(typeResponse);
        when(ticketService.assignTeam(
                ticketId, tenantId, userId, teamId
        )).thenReturn(teamResponse);

        TicketResponse actual = service.acceptSuggestion(ticketId, tenantId, userId);

        assertSame(teamResponse, actual);
        assertEquals(AiReviewStatus.ACCEPTED, analysis.getReviewStatus());
        verify(ticketService).changePriority(
                ticketId, tenantId, userId, TicketPriority.CRITICAL
        );
        verify(ticketService).changeType(
                ticketId, tenantId, userId, TicketType.INCIDENT
        );
        verify(ticketService).assignTeam(ticketId, tenantId, userId, teamId);
    }

    @Test
    void shouldAcceptSuggestionWithoutAssigningTeamWhenNoneWasSuggested() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        TicketAiAnalysis analysis = completedAnalysis(tenantId, ticketId, null);
        TicketResponse expected = ticketResponse(
                ticketId,
                null,
                TicketPriority.CRITICAL,
                TicketType.INCIDENT
        );
        when(analysisRepository.findByTicketIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(analysis));
        when(ticketService.changeType(
                ticketId, tenantId, userId, TicketType.INCIDENT
        )).thenReturn(expected);

        TicketResponse actual = service.acceptSuggestion(ticketId, tenantId, userId);

        assertSame(expected, actual);
        assertEquals(AiReviewStatus.ACCEPTED, analysis.getReviewStatus());
        verify(ticketService, never()).assignTeam(any(), any(), any(), any());
    }

    @Test
    void shouldRejectSuggestionAndReturnUpdatedAnalysis() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        TicketAiAnalysis analysis = completedAnalysis(
                tenantId,
                ticketId,
                UUID.randomUUID()
        );
        TicketAiAnalysisResponse expected = response(
                ticketId,
                AiAnalysisStatus.COMPLETED,
                AiReviewStatus.REJECTED
        );
        when(analysisRepository.findByTicketIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(analysis));
        when(mapper.toResponse(analysis)).thenReturn(expected);

        TicketAiAnalysisResponse actual = service.rejectSuggestion(ticketId, tenantId);

        assertSame(expected, actual);
        assertEquals(AiReviewStatus.REJECTED, analysis.getReviewStatus());
        verify(mapper).toResponse(analysis);
        verifyNoInteractions(ticketService);
    }

    @Test
    void shouldNotAcceptIncompleteAnalysis() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        TicketAiAnalysis analysis = new TicketAiAnalysis(
                ticket(tenantId, ticketId),
                MODEL
        );
        when(analysisRepository.findByTicketIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(analysis));

        InvalidAiAnalysisStateException exception = assertThrows(
                InvalidAiAnalysisStateException.class,
                () -> service.acceptSuggestion(ticketId, tenantId, userId)
        );

        assertEquals("AI analysis is not completed", exception.getMessage());
        assertEquals(AiReviewStatus.PENDING, analysis.getReviewStatus());
        verifyNoInteractions(ticketService);
    }

    @Test
    void shouldNotRejectIncompleteAnalysis() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        TicketAiAnalysis analysis = new TicketAiAnalysis(
                ticket(tenantId, ticketId),
                MODEL
        );
        when(analysisRepository.findByTicketIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(analysis));

        InvalidAiAnalysisStateException exception = assertThrows(
                InvalidAiAnalysisStateException.class,
                () -> service.rejectSuggestion(ticketId, tenantId)
        );

        assertEquals("AI analysis is not completed", exception.getMessage());
        assertEquals(AiReviewStatus.PENDING, analysis.getReviewStatus());
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldNotReviewAnalysisMoreThanOnce() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        TicketAiAnalysis analysis = completedAnalysis(tenantId, ticketId, null);
        analysis.reject();
        when(analysisRepository.findByTicketIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(analysis));

        InvalidAiAnalysisStateException exception = assertThrows(
                InvalidAiAnalysisStateException.class,
                () -> service.acceptSuggestion(ticketId, tenantId, userId)
        );

        assertEquals(
                "AI analysis has already been reviewed",
                exception.getMessage()
        );
        assertEquals(AiReviewStatus.REJECTED, analysis.getReviewStatus());
        verifyNoInteractions(ticketService);
    }

    @Test
    void shouldNotRejectAnalysisThatWasAlreadyAccepted() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        TicketAiAnalysis analysis = completedAnalysis(tenantId, ticketId, null);
        analysis.accept();
        when(analysisRepository.findByTicketIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(analysis));

        InvalidAiAnalysisStateException exception = assertThrows(
                InvalidAiAnalysisStateException.class,
                () -> service.rejectSuggestion(ticketId, tenantId)
        );

        assertEquals("AI analysis has already been reviewed", exception.getMessage());
        assertEquals(AiReviewStatus.ACCEPTED, analysis.getReviewStatus());
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectAcceptWhenAnalysisDoesNotExist() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(analysisRepository.findByTicketIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.empty());

        assertThrows(
                TicketAiAnalysisNotFoundException.class,
                () -> service.acceptSuggestion(ticketId, tenantId, userId)
        );

        verifyNoInteractions(ticketService);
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

    private TicketAiAnalysisPersistenceService.Work work(
            Ticket ticket,
            List<AiTeamOption> teams
    ) {
        return new TicketAiAnalysisPersistenceService.Work(
                ticket.getTitle(),
                ticket.getDescription(),
                ticket.getService().getName(),
                teams
        );
    }

    private TicketAiAnalysis completedAnalysis(
            UUID tenantId,
            UUID ticketId,
            UUID suggestedTeamId
    ) {
        TicketAiAnalysis analysis = new TicketAiAnalysis(
                ticket(tenantId, ticketId),
                MODEL
        );
        analysis.complete(
                TicketPriority.CRITICAL,
                TicketType.INCIDENT,
                suggestedTeamId,
                "Payments unavailable",
                "Production outage",
                List.of("Inspect payment service logs")
        );
        return analysis;
    }

    private TicketResponse ticketResponse(
            UUID ticketId,
            UUID teamId,
            TicketPriority priority,
            TicketType type
    ) {
        Instant now = Instant.now();
        return new TicketResponse(
                ticketId,
                "Payment unavailable",
                "Customers receive error 500",
                type,
                priority,
                TicketStatus.OPEN,
                UUID.randomUUID(),
                UUID.randomUUID(),
                null,
                teamId,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                now,
                now
        );
    }

    private TicketAiAnalysisResponse response(
            UUID ticketId,
            AiAnalysisStatus status
    ) {
        return response(ticketId, status, AiReviewStatus.PENDING);
    }

    private TicketAiAnalysisResponse response(
            UUID ticketId,
            AiAnalysisStatus status,
            AiReviewStatus reviewStatus
    ) {
        return new TicketAiAnalysisResponse(
                UUID.randomUUID(),
                ticketId,
                null,
                null,
                null,
                null,
                null,
                null,
                status,
                reviewStatus,
                MODEL,
                Instant.now(),
                Instant.now(),
                List.of()
        );
    }
}
