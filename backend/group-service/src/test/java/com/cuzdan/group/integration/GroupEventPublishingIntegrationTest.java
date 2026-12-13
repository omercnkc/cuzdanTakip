package com.cuzdan.group.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.common.messaging.MessagingConstants;
import com.cuzdan.group.support.AbstractIntegrationTest;
import com.cuzdan.group.support.RabbitEventProbe;
import com.cuzdan.group.support.RabbitEventProbe.Received;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

/**
 * 6.3: group-service olayları gerçekten RabbitMQ'ya (Testcontainers) gidiyor mu? HTTP isteğinin correlation id'si
 * mesaj başlığında mı? Başarısız istek (rollback) mesaj üretmiyor mu?
 */
class GroupEventPublishingIntegrationTest extends AbstractIntegrationTest {

    private static final long A = 1L;
    private static final long B = 2L;
    private static final Duration WAIT = Duration.ofSeconds(10);

    @Autowired
    private RabbitAdmin rabbitAdmin;
    @Autowired
    private RabbitTemplate rabbitTemplate;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void groupLifecycleEventsArePublishedWithCorrelationId() throws Exception {
        try (RabbitEventProbe probe = RabbitEventProbe.listen(rabbitAdmin, rabbitTemplate, "group.#")) {
            long groupId = objectMapper.readTree(as(A, post("/api/groups"), "{\"name\":\"Ev\"}", "corr-group-0001")
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
            String code = jdbc.queryForObject("SELECT invite_code FROM expense_groups WHERE id = ?", String.class,
                    groupId);

            as(B, post("/api/groups/join"), "{\"inviteCode\":\"" + code + "\"}", "corr-join-0002")
                    .andExpect(status().isOk());
            Received joined = probe.next(WAIT);
            assertThat(joined).isNotNull();
            assertThat(joined.envelope().eventType()).isEqualTo("group.member.joined");
            assertThat(joined.envelope().producer()).isEqualTo("group-service");
            assertThat(joined.envelope().correlationId()).isEqualTo("corr-join-0002");
            assertThat(joined.header(MessagingConstants.HEADER_CORRELATION_ID)).hasToString("corr-join-0002");
            assertThat(joined.message().getMessageProperties().getType()).isEqualTo("group.member.joined");
            assertThat(joined.envelope().payload()).containsEntry("groupId", (int) groupId)
                    .containsEntry("userId", (int) B).containsEntry("via", "INVITE_CODE");

            String expenseJson = as(B, post("/api/groups/" + groupId + "/expenses"), """
                    {"description":"Market","amount":100.00,"paidByUserId":2,"category":"FOOD",
                     "expenseDate":"2026-12-05","splitType":"EQUAL","participantIds":[1,2]}""", "corr-exp-0003")
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            long expenseId = objectMapper.readTree(expenseJson).get("id").asLong();

            Received created = probe.next(WAIT);
            assertThat(created.envelope().eventType()).isEqualTo("group.expense.created");
            assertThat(created.envelope().correlationId()).isEqualTo("corr-exp-0003");
            Map<String, Object> payload = created.envelope().payload();
            assertThat(payload).containsEntry("expenseId", (int) expenseId).containsEntry("groupName", "Ev")
                    .containsEntry("currency", "TRY").containsEntry("category", "FOOD")
                    .containsEntry("expenseDate", "2026-12-05");
            assertThat(((Number) payload.get("amount")).doubleValue()).isEqualTo(100.0);
            assertThat((List<?>) payload.get("shares")).hasSize(2);

            // Başkasının harcamasını MEMBER silemez → 403, işlem yok, olay yok
            as(A + 10, delete("/api/groups/" + groupId + "/expenses/" + expenseId), null, "corr-fail-0004")
                    .andExpect(status().is4xxClientError());
            as(B, delete("/api/groups/" + groupId + "/expenses/" + expenseId), null, "corr-del-0005")
                    .andExpect(status().isNoContent());
            Received deleted = probe.next(WAIT);
            assertThat(deleted.envelope().eventType()).isEqualTo("group.expense.deleted");
            assertThat(deleted.envelope().correlationId()).isEqualTo("corr-del-0005");

            assertThat(probe.next(Duration.ofMillis(500))).as("başka mesaj beklenmiyor").isNull();
        }
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request, String json, String correlationId)
            throws Exception {
        request.header(HttpHeaders.AUTHORIZATION, bearer(userId)).header("X-Correlation-Id", correlationId);
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(request);
    }
}
