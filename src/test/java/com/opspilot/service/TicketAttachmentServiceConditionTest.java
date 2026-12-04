package com.opspilot.service;

import com.opspilot.mapper.TicketAttachmentMapper;
import com.opspilot.repository.TicketAttachmentRepository;
import com.opspilot.repository.TicketRepository;
import com.opspilot.security.ticket.TicketAuthorizationPolicy;
import com.opspilot.storage.s3.S3StorageService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class TicketAttachmentServiceConditionTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TicketAttachmentService.class)
            .withBean(TicketRepository.class, () -> mock(TicketRepository.class))
            .withBean(TicketAttachmentRepository.class, () -> mock(TicketAttachmentRepository.class))
            .withBean(TicketAttachmentMapper.class, () -> mock(TicketAttachmentMapper.class))
            .withBean(TicketAuthorizationPolicy.class, () -> mock(TicketAuthorizationPolicy.class))
            .withBean(S3StorageService.class, () -> mock(S3StorageService.class));

    @Test
    void shouldNotRegisterServiceWhenS3IsDisabled() {
        contextRunner.withPropertyValues("opspilot.aws.s3.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(TicketAttachmentService.class));
    }

    @Test
    void shouldNotRegisterServiceWhenS3PropertyIsMissing() {
        contextRunner.run(context -> assertThat(context).doesNotHaveBean(TicketAttachmentService.class));
    }

    @Test
    void shouldRegisterServiceWhenS3IsEnabled() {
        contextRunner.withPropertyValues("opspilot.aws.s3.enabled=true")
                .run(context -> assertThat(context).hasSingleBean(TicketAttachmentService.class));
    }
}
