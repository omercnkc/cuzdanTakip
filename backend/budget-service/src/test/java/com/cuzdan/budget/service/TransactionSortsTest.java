package com.cuzdan.budget.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.common.exception.BaseException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

class TransactionSortsTest {

    @Test
    void siralamaYoksaTarihAzalanVeIdKullanilir() {
        Pageable result = TransactionSorts.sanitize(PageRequest.of(2, 20));

        assertThat(result.getPageNumber()).isEqualTo(2);
        assertThat(result.getPageSize()).isEqualTo(20);
        assertThat(result.getSort()).containsExactly(Sort.Order.desc("transactionDate"), Sort.Order.desc("id"));
    }

    @Test
    void izinliAlanlarKorunurSonaIdEklenir() {
        Pageable result = TransactionSorts.sanitize(
                PageRequest.of(0, 10, Sort.by(Sort.Order.asc("amount"), Sort.Order.desc("createdAt"))));

        assertThat(result.getSort()).containsExactly(
                Sort.Order.asc("amount"), Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"userId", "id", "description", "category.name", "amount;drop table", "AMOUNT"})
    void listedeOlmayanAlan400(String property) {
        assertThatThrownBy(() -> TransactionSorts.sanitize(PageRequest.of(0, 10, Sort.by(property))))
                .isInstanceOf(BaseException.class)
                .satisfies(e -> {
                    BaseException ex = (BaseException) e;
                    assertThat(ex.getErrorCode()).isEqualTo(BudgetErrorCode.INVALID_SORT_FIELD);
                    assertThat(ex.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getMessage()).contains("amount, createdAt, transactionDate");
                });
    }
}
