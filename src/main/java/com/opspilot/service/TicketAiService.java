package com.opspilot.service;

import com.opspilot.ai.AiProvider;
import com.opspilot.dto.ai.TicketAiResult;
import com.opspilot.dto.response.TicketAiAnalysisResponse;
import com.opspilot.dto.response.TicketResponse;
import com.opspilot.enums.AiAnalysisStatus;
import com.opspilot.enums.AiReviewStatus;
import com.opspilot.exception.AiProviderPermanentException;
import com.opspilot.exception.TicketAiAnalysisNotFoundException;
import com.opspilot.mapper.TicketAiAnalysisMapper;
import com.opspilot.model.TicketAiAnalysis;
import com.opspilot.repository.TicketAiAnalysisRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class TicketAiService {

    private final TicketAiAnalysisRepository ticketAiAnalysisRepository;
    private final TicketAiAnalysisMapper ticketAiAnalysisMapper;
    private final AiProvider aiProvider;
    private final TicketService ticketService;
    private final TicketAiAnalysisPersistenceService persistenceService;

    public TicketAiService(
            TicketAiAnalysisRepository ticketAiAnalysisRepository,
            TicketAiAnalysisMapper ticketAiAnalysisMapper,
            AiProvider aiProvider,
            TicketService ticketService,
            TicketAiAnalysisPersistenceService persistenceService
    ) {
        this.ticketAiAnalysisRepository = ticketAiAnalysisRepository;
        this.ticketAiAnalysisMapper = ticketAiAnalysisMapper;
        this.aiProvider = aiProvider;
        this.ticketService = ticketService;
        this.persistenceService = persistenceService;
    }

    public TicketAiAnalysisResponse analyze(UUID ticketId, UUID tenantId) {
        TicketAiAnalysisPersistenceService.Preparation preparation =
                persistenceService.prepare(ticketId, tenantId);
        if (!preparation.shouldProcess()) {
            return preparation.completedResponse();
        }

        TicketAiAnalysisPersistenceService.Work work = preparation.work();
        TicketAiResult result = aiProvider.analyzeTicket(
                work.title(),
                work.description(),
                work.managedServiceName(),
                work.availableTeams()
        );

        if (result.suggestedTeamId() != null &&
                work.availableTeams().stream().noneMatch(
                        team -> team.id().equals(result.suggestedTeamId())
                )) {
            throw new AiProviderPermanentException(
                    "AI suggested a team not available for this tenant"
            );
        }

        return persistenceService.complete(ticketId, tenantId, result);
    }

    @Transactional(readOnly = true)
    public TicketAiAnalysisResponse findByTicket(
            UUID ticketId,
            UUID tenantId
    ) {
        TicketAiAnalysis analysis = ticketAiAnalysisRepository
                .findByTicketIdAndTenantId(ticketId, tenantId)
                .orElseThrow(TicketAiAnalysisNotFoundException::new);

        return ticketAiAnalysisMapper.toResponse(analysis);
    }

    @Transactional
    public TicketResponse acceptSuggestion(UUID ticketId, UUID tenantId, UUID userId) {
        TicketAiAnalysis analysis = ticketAiAnalysisRepository
                .findByTicketIdAndTenantId(ticketId, tenantId)
                .orElseThrow(TicketAiAnalysisNotFoundException::new);

        if (analysis.getStatus() != AiAnalysisStatus.COMPLETED) {
            throw new IllegalStateException(
                    "AI analysis is not completed"
            );
        }

        if (analysis.getReviewStatus() != AiReviewStatus.PENDING) {
            throw new IllegalStateException(
                    "AI analysis has already been reviewed"
            );
        }

        ticketService.changePriority(ticketId, tenantId, userId, analysis.getSuggestedPriority());

        TicketResponse response = ticketService.changeType(ticketId, tenantId, userId, analysis.getSuggestedType());

        if (analysis.getSuggestedTeamId() != null) {
            response = ticketService.assignTeam(
                    ticketId,
                    tenantId,
                    userId,
                    analysis.getSuggestedTeamId()
            );
        }

        analysis.accept();

        return response;
    }

    @Transactional
    public TicketAiAnalysisResponse rejectSuggestion(UUID ticketId, UUID tenantId) {
        TicketAiAnalysis analysis = ticketAiAnalysisRepository
                .findByTicketIdAndTenantId(ticketId, tenantId)
                .orElseThrow(TicketAiAnalysisNotFoundException::new);

        if (analysis.getStatus() != AiAnalysisStatus.COMPLETED) {
            throw new IllegalStateException(
                    "AI analysis is not completed"
            );
        }

        if (analysis.getReviewStatus() != AiReviewStatus.PENDING) {
            throw new IllegalStateException(
                    "AI analysis has already been reviewed"
            );
        }

        analysis.reject();

        return ticketAiAnalysisMapper.toResponse(analysis);
    }
}
