package com.opspilot;

import com.opspilot.integration.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
		"spring.rabbitmq.listener.simple.auto-startup=false",
		"spring.mail.username=test@opspilot.com",
		"spring.mail.password=test-password"
})
class OpspilotApiApplicationTests extends PostgresIntegrationTest {

	@Autowired
	private ApplicationContext applicationContext;

	@Test
	void contextLoads() {
		assertThat(applicationContext.containsBean("outboxPublisherScheduler")).isFalse();
	}

}
