package com.opspilot.service;

import com.opspilot.ai.OllamaEmbeddingProvider;
import com.opspilot.repository.SimilarTicketProjection;
import com.opspilot.repository.TicketSolutionEmbeddingRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TicketSimilarityServiceTest {
    @Test void sendsTenantModelThresholdAndFiveResultLimit() {
        OllamaEmbeddingProvider provider = mock(OllamaEmbeddingProvider.class);
        TicketSolutionEmbeddingRepository repository = mock(TicketSolutionEmbeddingRepository.class);
        UUID tenantId = UUID.randomUUID();
        Double[] values = new Double[768];
        Arrays.fill(values, 0.0);
        values[0] = 1.0;
        when(provider.generateEmbedding(anyString())).thenReturn(Arrays.asList(values));
        when(provider.modelName()).thenReturn("nomic-embed-text");
        SimilarTicketProjection match = mock(SimilarTicketProjection.class);
        when(repository.findSimilarTickets(eq(tenantId), anyString(), eq("nomic-embed-text"), eq(0.8), eq(5)))
                .thenReturn(List.of(match));

        List<SimilarTicketProjection> result = new TicketSimilarityService(provider, repository, 0.8)
                .findSimilarTickets(tenantId, "Payment failure", "HTTP 500");

        assertEquals(List.of(match), result);
        verify(provider).generateEmbedding("Ticket: Payment failure\n\nDescription:\nHTTP 500\n");
        ArgumentCaptor<String> vector = ArgumentCaptor.forClass(String.class);
        verify(repository).findSimilarTickets(eq(tenantId), vector.capture(), eq("nomic-embed-text"), eq(0.8), eq(5));
        assertTrue(vector.getValue().startsWith("[1.0,0.0,"));
        assertEquals(768, vector.getValue().substring(1, vector.getValue().length() - 1).split(",").length);
    }

    @Test void zeroVectorDoesNotReachPgvector() {
        OllamaEmbeddingProvider provider = mock(OllamaEmbeddingProvider.class);
        TicketSolutionEmbeddingRepository repository = mock(TicketSolutionEmbeddingRepository.class);
        Double[] zeros = new Double[768];
        Arrays.fill(zeros, 0.0);
        when(provider.generateEmbedding(anyString())).thenReturn(Arrays.asList(zeros));
        TicketSimilarityService service = new TicketSimilarityService(provider, repository, 0.75);
        assertThrows(IllegalStateException.class,
                () -> service.findSimilarTickets(UUID.randomUUID(), "Title", "Description"));
        verifyNoInteractions(repository);
    }

    @Test void rejectsInvalidVectorsBeforeQuery() {
        OllamaEmbeddingProvider provider = mock(OllamaEmbeddingProvider.class);
        TicketSolutionEmbeddingRepository repository = mock(TicketSolutionEmbeddingRepository.class);
        when(provider.generateEmbedding(anyString())).thenReturn(List.of(1.0));
        TicketSimilarityService service = new TicketSimilarityService(provider, repository, 0.75);
        assertThrows(IllegalStateException.class,
                () -> service.findSimilarTickets(UUID.randomUUID(), "Title", "Description"));
        verifyNoInteractions(repository);
    }
}
