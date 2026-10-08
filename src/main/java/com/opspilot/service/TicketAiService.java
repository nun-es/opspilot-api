package com.opspilot.service;

import com.opspilot.ai.AiProvider;
import com.opspilot.dto.ai.AiTeamOption;
import com.opspilot.dto.ai.TicketAiResult;
import com.opspilot.dto.response.TicketAiAnalysisResponse;
import com.opspilot.dto.response.TicketResponse;
import com.opspilot.enums.AiAnalysisStatus;
import com.opspilot.enums.AiReviewStatus;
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
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class TicketAiService {

    private final TicketRepository ticketRepository;
    private final TicketAiAnalysisRepository ticketAiAnalysisRepository;
    private final TicketAiAnalysisMapper ticketAiAnalysisMapper;
    private final AiProvider aiProvider;
    private final String model;
    private final TicketService ticketService;
    private final TeamRepository teamRepository;

    public TicketAiService(
            TicketRepository ticketRepository,
            TicketAiAnalysisRepository ticketAiAnalysisRepository,
            TicketAiAnalysisMapper ticketAiAnalysisMapper,
            AiProvider aiProvider,
            @Value("${app.ai.ollama.model}") String model, TicketService ticketService, TeamRepository teamRepository
    ) {
        this.ticketRepository = ticketRepository;
        this.ticketAiAnalysisRepository = ticketAiAnalysisRepository;
        this.ticketAiAnalysisMapper = ticketAiAnalysisMapper;
        this.aiProvider = aiProvider;
        this.model = model;
        this.ticketService = ticketService;
        this.teamRepository = teamRepository;
    }

    @Transactional
    public TicketAiAnalysisResponse analyze(UUID ticketId, UUID tenantId) {
        Ticket ticket = ticketRepository.findByIdAndTenantId(ticketId, tenantId).orElseThrow(TicketNotFoundException::new);
        List<AiTeamOption> availableTeams = teamRepository.findAllByTenantId(tenantId).stream().map(team -> new AiTeamOption(team.getId(), team.getName())).toList();

        TicketAiAnalysis analysis = ticketAiAnalysisRepository.findByTicketIdAndTenantId(ticketId, tenantId)
                .orElseGet(() -> new TicketAiAnalysis(ticket, model));

        if (analysis.getId() != null) {
            analysis.retry(model);
        }

        ticketAiAnalysisRepository.save(analysis);

        try {
            TicketAiResult result = aiProvider.analyzeTicket(
                    ticket.getTitle(),
                    ticket.getDescription(),
                    ticket.getService().getName(),
                    availableTeams
            );

            if (result.suggestedTeamId() != null &&
                    availableTeams.stream().noneMatch(
                            team -> team.id().equals(result.suggestedTeamId())
                    )) {
                throw new IllegalStateException(
                        "AI suggested a team not available for this tenant"
                );
            }

            analysis.complete(
                    result.suggestedPriority(),
                    result.suggestedType(),
                    result.suggestedTeamId(),
                    result.summary(),
                    result.reason()
            );

        } catch (RuntimeException exception) {
            analysis.fail();
        }

        return ticketAiAnalysisMapper.toResponse(analysis);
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
