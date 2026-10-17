package com.opspilot.scheduler;

import com.opspilot.service.SlaMonitoringService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class SlaMonitoringScheduler {

    private final SlaMonitoringService slaMonitoringService;

    @Scheduled(
            fixedDelayString = "${app.sla.monitor-interval-ms:60000}"
    )
    public void execute() {
        int warnings = slaMonitoringService.checkExpiringSlas();
        int breaches = slaMonitoringService.checkBreachedSlas();

        log.info(
                "SLA monitoring completed: {} warnings, {} breaches",
                warnings,
                breaches
        );
    }
}
