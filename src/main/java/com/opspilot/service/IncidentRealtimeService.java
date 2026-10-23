package com.opspilot.service;

import com.opspilot.enums.IncidentStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class IncidentRealtimeService {
    private final ConcurrentHashMap<UUID, Set<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID tenantId) {
        SseEmitter emitter = new SseEmitter(30 * 60 * 1000L);
        emitters.computeIfAbsent(tenantId, ignored -> ConcurrentHashMap.newKeySet()).add(emitter);
        Runnable cleanup = () -> remove(tenantId, emitter);
        emitter.onCompletion(cleanup); emitter.onTimeout(cleanup); emitter.onError(error -> cleanup.run());
        try { emitter.send(SseEmitter.event().name("connected").data(new IncidentRealtimeEvent(Instant.now()))); }
        catch (IOException exception) { cleanup.run(); }
        return emitter;
    }

    public void publishAfterCommit(UUID tenantId, UUID incidentId, IncidentStatus status) {
        // The event deliberately carries no incident metadata: agents may only discover incidents
        // through the access-filtered REST query triggered by this refresh signal.
        Runnable publish = () -> publish(tenantId, new IncidentRealtimeEvent(Instant.now()));
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { publish.run(); }
            });
        } else publish.run();
    }

    private void publish(UUID tenantId, IncidentRealtimeEvent event) {
        Set<SseEmitter> tenantEmitters = emitters.getOrDefault(tenantId, Set.of());
        tenantEmitters.forEach(emitter -> { try { emitter.send(SseEmitter.event().name("incident-updated").data(event)); }
            catch (IOException exception) { remove(tenantId, emitter); } });
    }
    private void remove(UUID tenantId, SseEmitter emitter) { Set<SseEmitter> set=emitters.get(tenantId); if(set!=null){set.remove(emitter);if(set.isEmpty())emitters.remove(tenantId,set);} }
    public record IncidentRealtimeEvent(Instant occurredAt) {}
}
