package com.opspilot.service;

import com.opspilot.ai.AiProvider;
import com.opspilot.dto.ai.SimilarTicketContext;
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
import com.opspilot.messaging.producer.TicketCreatedProducer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.stereotype.Service;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class TicketAiService {

    private final TicketAiAnalysisRepository ticketAiAnalysisRepository;
    private final TicketAiAnalysisMapper ticketAiAnalysisMapper;
    private final AiProvider aiProvider;
    private final TicketService ticketService;
    private final TicketAiAnalysisPersistenceService persistenceService;
    private final TicketSimilarityService ticketSimilarityService;
    private final TicketCreatedProducer ticketCreatedProducer;
    private final int maxAttempts;

    @Autowired
    public TicketAiService(
            TicketAiAnalysisRepository ticketAiAnalysisRepository,
            TicketAiAnalysisMapper ticketAiAnalysisMapper,
            AiProvider aiProvider,
            TicketService ticketService,
            TicketAiAnalysisPersistenceService persistenceService, TicketSimilarityService ticketSimilarityService,
            TicketCreatedProducer ticketCreatedProducer,
            @Value("${app.ai.retry.max-attempts:5}") int maxAttempts
    ) {
        this.ticketAiAnalysisRepository = ticketAiAnalysisRepository;
        this.ticketAiAnalysisMapper = ticketAiAnalysisMapper;
        this.aiProvider = aiProvider;
        this.ticketService = ticketService;
        this.persistenceService = persistenceService;
        this.ticketSimilarityService = ticketSimilarityService;
        this.ticketCreatedProducer = ticketCreatedProducer;
        this.maxAttempts = maxAttempts;
    }

    public TicketAiService(TicketAiAnalysisRepository repository,TicketAiAnalysisMapper mapper,AiProvider provider,TicketService tickets,TicketAiAnalysisPersistenceService persistence,TicketSimilarityService similarity){this(repository,mapper,provider,tickets,persistence,similarity,null,5);}


    public TicketAiAnalysisResponse analyze(UUID ticketId, UUID tenantId) {
        TicketAiAnalysisPersistenceService.Preparation preparation =
                persistenceService.prepare(ticketId, tenantId);

        if (!preparation.shouldProcess()) {
            return preparation.completedResponse();
        }

        TicketAiAnalysisPersistenceService.Work work = preparation.work();

        List<SimilarTicketContext> similarTickets =
                ticketSimilarityService.findSimilarTickets(
                                tenantId,
                                work.title(),
                                work.description()
                        ).stream()
                        .map(result -> new SimilarTicketContext(
                                result.getTicketId(),
                                result.getTitle(),
                                result.getDescription(),
                                result.getResolutionDescription(),
                                result.getSimilarity()
                        ))
                        .toList();

        TicketAiResult result = aiProvider.analyzeTicket(
                work.title(),
                work.description(),
                work.managedServiceName(),
                work.availableTeams(),
                similarTickets
        );

        if (result.suggestedTeamId() != null &&
                work.availableTeams().stream().noneMatch(
                        team -> team.id().equals(result.suggestedTeamId())
                )) {
            throw new AiProviderPermanentException(
                    "AI suggested a team not available for this tenant"
            );
        }

        List<UUID> referencedTicketIds = similarTickets.stream()
                .map(SimilarTicketContext::ticketId)
                .distinct()
                .toList();

        return persistenceService.complete(ticketId, tenantId, result, referencedTicketIds);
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
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AGENT')")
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
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AGENT')")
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

    @Transactional
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'AGENT')")
    public TicketAiAnalysisResponse retry(UUID ticketId, UUID tenantId) {
        // The ticket lookup prevents a valid analysis id from ever crossing tenant boundaries.
        ticketService.findTicketById(ticketId, tenantId);
        TicketAiAnalysis analysis = ticketAiAnalysisRepository.findLockedByTicketIdAndTenantId(ticketId, tenantId)
                .orElseThrow(TicketAiAnalysisNotFoundException::new);
        if (!analysis.canRetry(maxAttempts)) throw new IllegalStateException("AI analysis is not eligible for retry");
        analysis.retry(analysis.getModelName());
        if(ticketCreatedProducer==null) throw new IllegalStateException("AI retry publisher is not available");
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { ticketCreatedProducer.publish(ticketId, tenantId); }
        });
        return ticketAiAnalysisMapper.toResponse(analysis);
    }
}
