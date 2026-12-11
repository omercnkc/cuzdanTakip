package com.cuzdan.budget.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.budget.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;

/** dev profilinde job'u elle tetikleme ucu (3.8): servis anahtarı ister ve cron ile aynı kilitten geçer. */
@ActiveProfiles("dev")
class JobControllerIntegrationTest extends AbstractIntegrationTest {

    private static final String KEY_HEADER = "X-Internal-Api-Key";
    private static final String KEY = "test-internal-key";

    @Test
    void jobCalisirSonucDonerHemenTekrarlanirsa409() throws Exception {
        mvc.perform(post("/internal/jobs/billOverdueJob/run").header(KEY_HEADER, KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.job").value("billOverdueJob"))
                .andExpect(jsonPath("$.counts.overdue").value(0))
                .andExpect(jsonPath("$.counts.failed").value(0))
                .andExpect(jsonPath("$.date").isString());

        // lockAtLeastFor (1 dk): az önce çalışan job tekrar çalışmaz
        mvc.perform(post("/internal/jobs/billOverdueJob/run").header(KEY_HEADER, KEY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("JOB_LOCKED"));
    }

    @Test
    void bilinmeyenJob404() throws Exception {
        mvc.perform(post("/internal/jobs/yokJob/run").header(KEY_HEADER, KEY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("JOB_NOT_FOUND"));
    }

    @Test
    void servisAnahtariOlmadan401KullaniciTokeniYetmez() throws Exception {
        mvc.perform(post("/internal/jobs/billOverdueJob/run"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/internal/jobs/billOverdueJob/run").header("Authorization", bearer(1L)))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/internal/jobs/billOverdueJob/run").header(KEY_HEADER, "yanlis-anahtar"))
                .andExpect(status().isUnauthorized());
    }
}
