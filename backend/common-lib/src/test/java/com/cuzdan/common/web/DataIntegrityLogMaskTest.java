package com.cuzdan.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Veri bütünlüğü ihlali loglanırken çakışan değer (ör. e-posta) maskelenir, kısıt adı kalır (8.6). */
class DataIntegrityLogMaskTest {

    private static String mask(String message) {
        return OptionalExceptionHandlers.DataHandler.maskValues(message);
    }

    @Test
    void duplicateEntryValueIsMasked_constraintNameKept() {
        assertThat(mask("Duplicate entry 'ayse@example.com' for key 'users.uk_users_email'"))
                .isEqualTo("Duplicate entry '***' for key 'users.uk_users_email'");
    }

    @Test
    void compositeValueWithQuotesIsFullyMasked() {
        assertThat(mask("Duplicate entry '42-Ev'in kirası' for key 'uk_x'"))
                .isEqualTo("Duplicate entry '***' for key 'uk_x'")
                .doesNotContain("kira");
    }

    @Test
    void messagesWithoutValuesAreUnchanged() {
        String fk = "Cannot add or update a child row: a foreign key constraint fails (`budget_db`.`budgets`)";

        assertThat(mask(fk)).isEqualTo(fk);
        assertThat(mask(null)).isNull();
    }
}
