package com.opspilot.service;

import com.opspilot.dto.ai.AiTeamOption;
import com.opspilot.dto.ai.TicketAiResult;
import com.opspilot.dto.response.TicketAiAnalysisResponse;
import com.opspilot.enums.AiAnalysisStatus;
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

import java.util.List;
import java.util.UUID;

@Service
public class TicketAiAnalysisPersistenceService {

    private final TicketRepository ticketRepository;
    private final TicketAiAnalysisRepository analysisRepository;
    private final TicketAiAnalysisMapper mapper;
    private final TeamRepository teamRepository;
    private final String model;

    public TicketAiAnalysisPersistenceService(
            TicketRepository ticketRepository,
            TicketAiAnalysisRepository analysisRepository,
            TicketAiAnalysisMapper mapper,
            TeamRepository teamRepository,
            @Value("${app.ai.ollama.model}") String model
    ) {
        this.ticketRepository = ticketRepository;
        this.analysisRepository = analysisRepository;
        this.mapper = mapper;
        this.teamRepository = teamRepository;
        this.model = model;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Preparation prepare(UUID ticketId, UUID tenantId) {
        Ticket ticket = ticketRepository.findByIdAndTenantId(ticketId, tenantId)
                .orElseThrow(TicketNotFoundException::new);
        TicketAiAnalysis analysis = analysisRepository
                .findLockedByTicketIdAndTenantId(ticketId, tenantId)
                .orElse(null);

        if (analysis != null && (analysis.getStatus() == AiAnalysisStatus.COMPLETED || analysis.getStatus() == AiAnalysisStatus.PROCESSING)) {
            return Preparation.skip(mapper.toResponse(analysis));
        }

        if (analysis == null) {
            analysis = new TicketAiAnalysis(ticket, model);
            analysisRepository.saveAndFlush(analysis);
        }

        analysis.startProcessing();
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
        ));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public TicketAiAnalysisResponse complete(
            UUID ticketId,
            UUID tenantId,
            TicketAiResult result,
            List<UUID> referencedTicketIds
    ) {
        TicketAiAnalysis analysis = analysisRepository
                .findByTicketIdAndTenantId(ticketId, tenantId)
                .orElseThrow(TicketAiAnalysisNotFoundException::new);

        if (analysis.getStatus() == AiAnalysisStatus.PROCESSING) {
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
    public void markFailed(UUID ticketId, UUID tenantId) {
        markFailed(ticketId, tenantId, null);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(UUID ticketId, UUID tenantId, Throwable failure) {
        analysisRepository.findByTicketIdAndTenantId(ticketId, tenantId)
                .filter(analysis -> analysis.getStatus() != AiAnalysisStatus.COMPLETED)
                .ifPresent(analysis -> {
                    Throwable root = failure;
                    while (root != null && root.getCause() != null) root = root.getCause();
                    String type = root instanceof com.opspilot.exception.AiProviderPermanentException ? "PERMANENT" : "TRANSIENT";
                    analysis.fail(root == null ? "Analysis failed" : root.getMessage(), type);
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
            TicketAiAnalysisResponse completedResponse
    ) {
        public static Preparation process(Work work) {
            return new Preparation(work, null);
        }

        public static Preparation skip(TicketAiAnalysisResponse response) {
            return new Preparation(null, response);
        }

        public boolean shouldProcess() {
            return work != null;
        }
    }
}
