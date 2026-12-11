package com.cuzdan.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.common.exception.CommonErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

class OptimisticLockHandlerTest {

    @Test
    void iyimserKilitCakismasi409DonerTeknikDetayGizlenir() {
        // Hibernate'in @Version çakışmasında Spring Data'nın fırlattığı tip
        var ex = new ObjectOptimisticLockingFailureException("com.cuzdan.budget.entity.Subscription", 5L);

        ResponseEntity<ErrorResponse> response = new OptionalExceptionHandlers.DataHandler()
                .handleOptimisticLock(ex, new MockHttpServletRequest("PATCH", "/api/subscriptions/5/status"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().code()).isEqualTo(CommonErrorCode.CONCURRENT_MODIFICATION.code());
        assertThat(response.getBody().message()).doesNotContain("Subscription");
    }
}
