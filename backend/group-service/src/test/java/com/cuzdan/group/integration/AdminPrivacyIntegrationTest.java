package com.cuzdan.group.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.group.support.AbstractIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * Gizlilik kuralı (plan §13.2, §13.3; Faz 7 "bitti sayılır"): ADMIN'in gruplarda özel yetkisi yoktur. Üyesi olmadığı
 * grubun ayrıntısını, harcamalarını ve bakiyelerini göremez; grup listesinde yalnızca kendi grupları vardır.
 */
class AdminPrivacyIntegrationTest extends AbstractIntegrationTest {

    private static final long OWNER = 3101L;
    private static final long ADMIN = 1L;

    private long groupId;

    @BeforeEach
    void seed() throws Exception {
        String body = mvc.perform(post("/api/groups").header("Authorization", bearer(OWNER))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Ev\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        Matcher id = Pattern.compile("\"id\"\\s*:\\s*(\\d+)").matcher(body);
        id.find();
        groupId = Long.parseLong(id.group(1));
    }

    @Test
    void adminUyesiOlmadigiGrubunHicbirVerisiniGoremez() throws Exception {
        String admin = bearer(ADMIN, "ADMIN");
        for (String path : new String[] {"/api/groups/" + groupId, "/api/groups/" + groupId + "/expenses",
                "/api/groups/" + groupId + "/balances"}) {
            mvc.perform(get(path).header("Authorization", admin))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("GROUP_NOT_MEMBER"));
        }
    }

    @Test
    void adminGrupListesindeYalnizcaKendiGruplariniGorur() throws Exception {
        mvc.perform(get("/api/groups").header("Authorization", bearer(ADMIN, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }
}
