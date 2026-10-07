package com.opspilot.service;

import com.opspilot.ai.AiProvider;
import com.opspilot.dto.ai.TicketAiResult;
import com.opspilot.dto.response.TicketAiAnalysisResponse;
import com.opspilot.exception.TicketAiAnalysisNotFoundException;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.mapper.TicketAiAnalysisMapper;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketAiAnalysis;
import com.opspilot.repository.TicketAiAnalysisRepository;
import com.opspilot.repository.TicketRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class TicketAiService {

    private final TicketRepository ticketRepository;
    private final TicketAiAnalysisRepository ticketAiAnalysisRepository;
    private final TicketAiAnalysisMapper ticketAiAnalysisMapper;
    private final AiProvider aiProvider;
    private final String model;

    public TicketAiService(
            TicketRepository ticketRepository,
            TicketAiAnalysisRepository ticketAiAnalysisRepository,
            TicketAiAnalysisMapper ticketAiAnalysisMapper,
            AiProvider aiProvider,
            @Value("${app.ai.ollama.model}") String model
    ) {
        this.ticketRepository = ticketRepository;
        this.ticketAiAnalysisRepository = ticketAiAnalysisRepository;
        this.ticketAiAnalysisMapper = ticketAiAnalysisMapper;
        this.aiProvider = aiProvider;
        this.model = model;
    }

    @Transactional
    public TicketAiAnalysisResponse analyze(UUID ticketId, UUID tenantId) {
        Ticket ticket = ticketRepository.findByIdAndTenantId(ticketId, tenantId).orElseThrow(TicketNotFoundException::new);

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
                    ticket.getService().getName()
            );

            analysis.complete(
                    result.suggestedPriority(),
                    result.suggestedType(),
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
}
