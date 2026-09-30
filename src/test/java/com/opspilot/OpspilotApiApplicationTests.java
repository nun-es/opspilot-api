package com.opspilot;

import com.opspilot.integration.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
		"spring.rabbitmq.listener.simple.auto-startup=false",
		"spring.mail.username=test@opspilot.com",
		"spring.mail.password=test-password"
})
class OpspilotApiApplicationTests extends PostgresIntegrationTest {

	@Test
	void contextLoads() {
	}

}
