package org.notificationservice.integration;

import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.notificationservice.dto.UserEvent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest
@Testcontainers
class EmailIntegrationTest {

    @Container
    static final KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.4.0"));

    @RegisterExtension
    static GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.SMTP)
            .withConfiguration(GreenMailConfiguration.aConfig().withUser("test", "test"))
            .withPerMethodLifecycle(false);

    @Autowired
    private KafkaTemplate<String, Object> kafkaTemplate;

    @DynamicPropertySource
    static void overrideProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
        registry.add("spring.mail.host", () -> greenMail.getSmtp().getBindTo());
        registry.add("spring.mail.port", () -> greenMail.getSmtp().getPort());
    }

    @Test
    void shouldSendEmailOnUserCreateEvent() {
        UserEvent event = new UserEvent("CREATE", "newuser@example.com");

        kafkaTemplate.send("user-events", event);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            MimeMessage[] receivedMessages = greenMail.getReceivedMessages();
            assertThat(receivedMessages).hasSize(1);
            assertThat(receivedMessages[0].getAllRecipients()[0].toString()).isEqualTo("newuser@example.com");
            assertThat(receivedMessages[0].getSubject()).isEqualTo("Создание аккаунта");
        });
    }

    @Test
    void shouldSendEmailOnUserDeleteEvent() {
        UserEvent event = new UserEvent("DELETE", "deleteduser@example.com");

        kafkaTemplate.send("user-events", event);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            MimeMessage[] receivedMessages = greenMail.getReceivedMessages();
            boolean found = false;
            for (MimeMessage msg : receivedMessages) {
                if (msg.getAllRecipients()[0].toString().equals("deleteduser@example.com")) {
                    assertThat(msg.getSubject()).isEqualTo("Удаление аккаунта");
                    found = true;
                    break;
                }
            }
            assertThat(found).isTrue();
        });
    }
}