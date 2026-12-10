package com.cuzdan.budget.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Sorgu davranışının kendisi gerçek MySQL'de doğrulanır (canlı test / Faz 2.7); burada LIKE kaçışı. */
class TransactionSpecificationsTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "market|market",
            "%50|\\%50",
            "a_b|a\\_b",
            "c:\\yol|c:\\\\yol",
            "%_\\|\\%\\_\\\\"
    })
    void likeJokerleriKacislanir(String input, String expected) {
        assertThat(TransactionSpecifications.escapeLike(input)).isEqualTo(expected);
    }
}
