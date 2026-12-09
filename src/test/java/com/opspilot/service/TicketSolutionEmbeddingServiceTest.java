package com.opspilot.service;

import com.opspilot.ai.OllamaEmbeddingProvider;
import com.opspilot.enums.TicketStatus;
import com.opspilot.model.Tenant;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketSolutionEmbedding;
import com.opspilot.repository.TicketRepository;
import com.opspilot.repository.TicketSolutionEmbeddingRepository;
import com.opspilot.support.RecordingTransactionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TicketSolutionEmbeddingServiceTest {
    @Mock TicketRepository tickets;
    @Mock TicketSolutionEmbeddingRepository embeddings;
    @Mock OllamaEmbeddingProvider provider;
    @Mock Ticket ticket;
    @Mock Tenant tenant;
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private TicketSolutionEmbeddingService service;
    private final UUID tenantId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();

    @BeforeEach void setUp() {
        service = new TicketSolutionEmbeddingService(tickets, embeddings, provider, transactions.template());
    }

    private void resolvedTicket() {
        when(tickets.findByIdAndTenantId(ticketId, tenantId)).thenReturn(Optional.of(ticket));
        lenient().when(tickets.findForEmbeddingByIdAndTenant_Id(ticketId, tenantId)).thenReturn(Optional.of(ticket));
        when(ticket.getStatus()).thenReturn(TicketStatus.RESOLVED);
        when(ticket.getResolutionDescription()).thenReturn("Restarted worker");
        when(ticket.getTitle()).thenReturn("Payment failure");
        when(ticket.getDescription()).thenReturn("HTTP 500");
        when(provider.modelName()).thenReturn("nomic-embed-text");
    }

    private List<Double> vector() {
        Double[] values = new Double[768];
        Arrays.fill(values, 0.0);
        values[0] = 1.0;
        return Arrays.asList(values);
    }

    @Test void indexesResolvedTicketWithExpectedContentAndAssociations() {
        resolvedTicket();
        when(ticket.getId()).thenReturn(ticketId);
        when(ticket.getTenant()).thenReturn(tenant);
        when(tenant.getId()).thenReturn(tenantId);
        when(provider.generateEmbedding(anyString())).thenReturn(vector());

        service.indexTicket(tenantId, ticketId);

        verify(provider).generateEmbedding("Ticket: Payment failure\n\nDescription:\nHTTP 500\n\nResolution:\nRestarted worker\n");
        ArgumentCaptor<TicketSolutionEmbedding> saved = ArgumentCaptor.forClass(TicketSolutionEmbedding.class);
        verify(embeddings).save(saved.capture());
        assertEquals(tenantId, saved.getValue().getTenantId());
        assertEquals(ticketId, saved.getValue().getTicketId());
        assertEquals("nomic-embed-text", saved.getValue().getEmbeddingModel());
        assertEquals(64, saved.getValue().getContentHash().length());
        assertEquals(768, saved.getValue().getEmbedding().length);
    }

    @Test void skipsUnchangedContentAndModel() {
        resolvedTicket();
        when(ticket.getId()).thenReturn(ticketId);
        when(ticket.getTenant()).thenReturn(tenant);
        when(tenant.getId()).thenReturn(tenantId);
        when(provider.generateEmbedding(anyString())).thenReturn(vector());
        service.indexTicket(tenantId, ticketId);
        ArgumentCaptor<TicketSolutionEmbedding> saved = ArgumentCaptor.forClass(TicketSolutionEmbedding.class);
        verify(embeddings).save(saved.capture());
        reset(provider, embeddings);
        when(provider.modelName()).thenReturn("nomic-embed-text");
        when(embeddings.findByTenantIdAndTicketId(tenantId, ticketId)).thenReturn(Optional.of(saved.getValue()));

        service.indexTicket(tenantId, ticketId);

        verify(provider).modelName();
        verifyNoMoreInteractions(provider);
        verify(embeddings, never()).save(any());
    }

    @Test void failedOrWrongDimensionEmbeddingDoesNotPersist() {
        resolvedTicket();
        when(provider.generateEmbedding(anyString())).thenThrow(new IllegalStateException("Ollama down"));
        assertThrows(IllegalStateException.class, () -> service.indexTicket(tenantId, ticketId));
        verify(embeddings, never()).save(any());

        reset(provider);
        when(provider.modelName()).thenReturn("nomic-embed-text");
        when(provider.generateEmbedding(anyString())).thenReturn(List.of(1.0));
        assertThrows(IllegalStateException.class, () -> service.indexTicket(tenantId, ticketId));
        verify(embeddings, never()).save(any());
    }

    @Test void zeroVectorIsRejectedForCosineIndex() {
        resolvedTicket();
        Double[] zeros = new Double[768];
        Arrays.fill(zeros, 0.0);
        when(provider.generateEmbedding(anyString())).thenReturn(Arrays.asList(zeros));
        assertThrows(IllegalStateException.class, () -> service.indexTicket(tenantId, ticketId));
        verify(embeddings, never()).save(any());
    }

    @Test void unresolvedTicketIsNotIndexed() {
        when(tickets.findByIdAndTenantId(ticketId, tenantId)).thenReturn(Optional.of(ticket));
        when(ticket.getStatus()).thenReturn(TicketStatus.OPEN);
        service.indexTicket(tenantId, ticketId);
        verifyNoInteractions(provider);
        verify(embeddings, never()).save(any());
    }

    @Test void missingTicketIsReportedAsTicketNotFound() {
        when(tickets.findByIdAndTenantId(ticketId, tenantId)).thenReturn(Optional.empty());

        assertThrows(TicketNotFoundException.class, () -> service.indexTicket(tenantId, ticketId));

        verifyNoInteractions(provider);
        verify(embeddings, never()).save(any());
    }

    @Test void generatesEmbeddingWithoutTransactionAndLocksTicketOnlyToStore() {
        resolvedTicket();
        when(ticket.getId()).thenReturn(ticketId);
        when(ticket.getTenant()).thenReturn(tenant);
        when(tenant.getId()).thenReturn(tenantId);
        when(provider.generateEmbedding(anyString())).thenAnswer(invocation -> {
            assertFalse(transactions.inTransaction(), "Ollama must be called outside a transaction");
            return vector();
        });

        service.indexTicket(tenantId, ticketId);

        InOrder order = inOrder(provider, tickets, embeddings);
        order.verify(provider).generateEmbedding(anyString());
        order.verify(tickets).findForEmbeddingByIdAndTenant_Id(ticketId, tenantId);
        order.verify(embeddings).save(any(TicketSolutionEmbedding.class));
    }

    @Test void ticketReopenedWhileEmbeddingIsGeneratedIsNotIndexed() {
        resolvedTicket();
        when(provider.generateEmbedding(anyString())).thenAnswer(invocation -> {
            when(ticket.getStatus()).thenReturn(TicketStatus.IN_PROGRESS);
            return vector();
        });

        service.indexTicket(tenantId, ticketId);

        verify(embeddings, never()).save(any());
    }
}
