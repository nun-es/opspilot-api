package com.opspilot.service;

import com.opspilot.dto.ai.AiTeamOption;
import com.opspilot.dto.ai.TicketAiResult;
import com.opspilot.dto.response.TicketAiAnalysisResponse;
import com.opspilot.enums.AiAnalysisStatus;
import com.opspilot.exception.TicketAiAnalysisInProgressException;
import com.opspilot.exception.TicketAiAnalysisNotFoundException;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.mapper.TicketAiAnalysisMapper;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketAiAnalysis;
import com.opspilot.repository.TeamRepository;
import com.opspilot.repository.TicketAiAnalysisRepository;
import com.opspilot.repository.TicketRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class TicketAiAnalysisPersistenceService {

    private final TicketRepository ticketRepository;
    private final TicketAiAnalysisRepository analysisRepository;
    private final TicketAiAnalysisMapper mapper;
    private final TeamRepository teamRepository;
    private final String model;
    private final Duration processingLeaseDuration;

    public TicketAiAnalysisPersistenceService(
            TicketRepository ticketRepository,
            TicketAiAnalysisRepository analysisRepository,
            TicketAiAnalysisMapper mapper,
            TeamRepository teamRepository,
            @Value("${app.ai.ollama.model}") String model,
            @Value("${app.ai.processing-lease-duration:6m}")
            Duration processingLeaseDuration
    ) {
        if (processingLeaseDuration.isNegative()
                || processingLeaseDuration.isZero()) {
            throw new IllegalArgumentException(
                    "AI processing lease duration must be positive"
            );
        }
        this.ticketRepository = ticketRepository;
        this.analysisRepository = analysisRepository;
        this.mapper = mapper;
        this.teamRepository = teamRepository;
        this.model = model;
        this.processingLeaseDuration = processingLeaseDuration;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Preparation prepare(UUID ticketId, UUID tenantId) {
        Ticket ticket = ticketRepository
                .findForAiAnalysisByIdAndTenant_Id(ticketId, tenantId)
                .orElseThrow(TicketNotFoundException::new);
        TicketAiAnalysis analysis = analysisRepository
                .findForProcessing(ticketId, tenantId)
                .orElse(null);

        if (analysis != null && analysis.getStatus() == AiAnalysisStatus.COMPLETED) {
            return Preparation.skip(mapper.toResponse(analysis));
        }

        Instant now = Instant.now();
        if (analysis != null && analysis.hasActiveProcessingClaim(now)) {
            throw new TicketAiAnalysisInProgressException();
        }

        if (analysis == null) {
            analysis = new TicketAiAnalysis(ticket, model);
        } else if (analysis.getStatus() == AiAnalysisStatus.FAILED) {
            // A FAILED message only comes back here after an explicit/manual requeue.
            analysis.retry(model);
        }

        UUID processingToken = UUID.randomUUID();
        analysis.claimProcessing(
                processingToken,
                now.plus(processingLeaseDuration)
        );
        analysisRepository.saveAndFlush(analysis);

        List<AiTeamOption> teams = teamRepository.findAllByTenantId(tenantId)
                .stream()
                .map(team -> new AiTeamOption(team.getId(), team.getName()))
                .toList();

        return Preparation.process(new Work(
                ticket.getTitle(),
                ticket.getDescription(),
                ticket.getService().getName(),
                teams
        ), processingToken);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public TicketAiAnalysisResponse complete(
            UUID ticketId,
            UUID tenantId,
            TicketAiResult result,
            List<UUID> referencedTicketIds,
            UUID processingToken
    ) {
        TicketAiAnalysis analysis = analysisRepository
                .findForProcessing(ticketId, tenantId)
                .orElseThrow(TicketAiAnalysisNotFoundException::new);

        if (!analysis.isClaimedBy(processingToken)) {
            throw new TicketAiAnalysisInProgressException();
        }
        if (analysis.getStatus() == AiAnalysisStatus.PENDING) {
            analysis.complete(
                    result.suggestedPriority(),
                    result.suggestedType(),
                    result.suggestedTeamId(),
                    result.summary(),
                    result.reason(),
                    result.suggestedActions()
            );
            analysis.setReferencedTickets(referencedTicketIds);
            analysisRepository.saveAndFlush(analysis);
        }

        return mapper.toResponse(analysis);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void releaseClaim(
            UUID ticketId,
            UUID tenantId,
            UUID processingToken
    ) {
        analysisRepository.findForProcessing(ticketId, tenantId)
                .filter(analysis -> analysis.isClaimedBy(processingToken))
                .ifPresent(analysis -> {
                    analysis.clearProcessingClaim();
                    analysisRepository.saveAndFlush(analysis);
                });
    }

    /** Terminal retry decision: only unclaimed/expired work may be failed. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(UUID ticketId, UUID tenantId) {
        // Terminal delivery decision, not a worker-owned transition. Never revoke
        // a live claim: a duplicate delivery may already have started new work.
        analysisRepository.findForProcessing(ticketId, tenantId)
                .filter(analysis -> analysis.getStatus() != AiAnalysisStatus.COMPLETED)
                .filter(analysis -> !analysis.hasActiveProcessingClaim(Instant.now()))
                .ifPresent(analysis -> {
                    analysis.fail();
                    analysisRepository.saveAndFlush(analysis);
                });
    }

    /** Worker-owned failure: like completion/release, fenced by the current token. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailedForClaim(UUID ticketId, UUID tenantId, UUID processingToken) {
        analysisRepository.findForProcessing(ticketId, tenantId)
                .filter(analysis -> analysis.isClaimedBy(processingToken))
                .filter(analysis -> analysis.getStatus() != AiAnalysisStatus.COMPLETED)
                .ifPresent(analysis -> {
                    analysis.fail();
                    analysisRepository.saveAndFlush(analysis);
                });
    }

    public record Work(
            String title,
            String description,
            String managedServiceName,
            List<AiTeamOption> availableTeams
    ) {
    }

    public record Preparation(
            Work work,
            TicketAiAnalysisResponse completedResponse,
            UUID processingToken
    ) {
        public static Preparation process(Work work, UUID processingToken) {
            return new Preparation(
                    Objects.requireNonNull(work),
                    null,
                    Objects.requireNonNull(processingToken)
            );
        }

        public static Preparation process(Work work) {
            return process(work, UUID.randomUUID());
        }

        public static Preparation skip(TicketAiAnalysisResponse response) {
            return new Preparation(null, Objects.requireNonNull(response), null);
        }

        public boolean shouldProcess() {
            return work != null;
        }
    }
}
