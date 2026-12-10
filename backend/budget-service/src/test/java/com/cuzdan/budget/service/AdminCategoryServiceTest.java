package com.cuzdan.budget.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.budget.dto.request.CategoryCreateRequest;
import com.cuzdan.budget.dto.request.CategoryUpdateRequest;
import com.cuzdan.budget.dto.response.AdminCategoryResponse;
import com.cuzdan.budget.dto.response.CategoryDeleteResponse;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.SystemCategoryCodes;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.budget.mapper.CategoryMapperImpl;
import com.cuzdan.budget.repository.CategoryRepository;
import com.cuzdan.budget.repository.TransactionRepository;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AdminCategoryServiceTest {

    private static final Long ADMIN_ID = 1L;

    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private TransactionRepository transactionRepository;

    private AdminCategoryService service;

    @BeforeEach
    void setUp() {
        service = new AdminCategoryService(categoryRepository, transactionRepository, new CategoryMapperImpl());
    }

    @Test
    void listTipeGoreSuzerVeKorunanKategoriyiIsaretler() {
        when(categoryRepository.findSystem()).thenReturn(List.of(
                system(4L, "GROCERY", "Market", TransactionType.EXPENSE),
                system(11L, SystemCategoryCodes.GROUP_EXPENSE, "Grup Harcaması", TransactionType.EXPENSE),
                system(1L, "SALARY", "Maaş", TransactionType.INCOME)));

        List<AdminCategoryResponse> expense = service.list(TransactionType.EXPENSE);

        assertThat(expense).extracting(AdminCategoryResponse::id).containsExactly(4L, 11L);
        assertThat(expense).extracting(AdminCategoryResponse::deletable).containsExactly(true, false);
        assertThat(expense.get(1).code()).isEqualTo("GROUP_EXPENSE");
        assertThat(service.list(null)).hasSize(3);
    }

    @Test
    void createYeniSistemKategorisiKodsuzOlusur() {
        when(categoryRepository.findSystemByTypeAndName(TransactionType.EXPENSE, "Eğitim")).thenReturn(Optional.empty());
        when(categoryRepository.save(any(Category.class))).thenAnswer(inv -> withId(inv.getArgument(0), 30L));

        AdminCategoryResponse result = service.create(ADMIN_ID, createRequest(" Eğitim "));

        assertThat(result).isEqualTo(new AdminCategoryResponse(30L, null, "Eğitim", TransactionType.EXPENSE,
                "bi-book", "#0EA5E9", true, true));
    }

    @Test
    void createAktifAyniAdda409() {
        when(categoryRepository.findSystemByTypeAndName(TransactionType.EXPENSE, "Market"))
                .thenReturn(Optional.of(system(4L, "GROCERY", "Market", TransactionType.EXPENSE)));

        assertThatThrownBy(() -> service.create(ADMIN_ID, createRequest("Market")))
                .isInstanceOf(ConflictException.class)
                .satisfies(e -> assertThat(((BaseException) e).getErrorCode()).isEqualTo(BudgetErrorCode.CATEGORY_NAME_EXISTS));
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void createPasifAyniAdYenidenAktiflesir() {
        Category inactive = system(9L, null, "eğitim", TransactionType.EXPENSE);
        inactive.deactivate();
        when(categoryRepository.findSystemByTypeAndName(TransactionType.EXPENSE, "Eğitim")).thenReturn(Optional.of(inactive));

        AdminCategoryResponse result = service.create(ADMIN_ID, createRequest("Eğitim"));

        assertThat(result.id()).isEqualTo(9L);
        assertThat(result.active()).isTrue();
        assertThat(result.name()).isEqualTo("Eğitim");
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void updateKorunanKategorininAdiDegisebilir() {
        Category group = system(11L, SystemCategoryCodes.GROUP_EXPENSE, "Grup Harcaması", TransactionType.EXPENSE);
        when(categoryRepository.findSystemById(11L)).thenReturn(Optional.of(group));
        when(categoryRepository.findSystemByTypeAndName(TransactionType.EXPENSE, "Ortak Harcama")).thenReturn(Optional.empty());

        AdminCategoryResponse result = service.update(ADMIN_ID, 11L, new CategoryUpdateRequest("Ortak Harcama", "bi-people", "#14b8a6"));

        assertThat(result.name()).isEqualTo("Ortak Harcama");
        assertThat(result.code()).isEqualTo(SystemCategoryCodes.GROUP_EXPENSE);
    }

    @Test
    void updateBaskaSistemKategorisininAdina409() {
        when(categoryRepository.findSystemById(4L)).thenReturn(Optional.of(system(4L, "GROCERY", "Market", TransactionType.EXPENSE)));
        when(categoryRepository.findSystemByTypeAndName(TransactionType.EXPENSE, "Kira"))
                .thenReturn(Optional.of(system(6L, "RENT", "Kira", TransactionType.EXPENSE)));

        assertThatThrownBy(() -> service.update(ADMIN_ID, 4L, new CategoryUpdateRequest("Kira", "bi-cart", "#000000")))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void kullaniciKategorisiAdminUcNoktasindan404() {
        // findSystemById user_id IS NULL koşulunu içerir; kullanıcı kategorisi için boş döner
        when(categoryRepository.findSystemById(20L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(ADMIN_ID, 20L, new CategoryUpdateRequest("X", "bi-cup", "#000000")))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.delete(ADMIN_ID, 20L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deleteKorunanKategoride409() {
        Category group = system(11L, SystemCategoryCodes.GROUP_EXPENSE, "Grup Harcaması", TransactionType.EXPENSE);
        when(categoryRepository.findSystemById(11L)).thenReturn(Optional.of(group));

        assertThatThrownBy(() -> service.delete(ADMIN_ID, 11L))
                .isInstanceOf(ConflictException.class)
                .satisfies(e -> assertThat(((BaseException) e).getErrorCode())
                        .isEqualTo(BudgetErrorCode.SYSTEM_CATEGORY_PROTECTED))
                .hasMessageContaining("Grup Harcaması");
        assertThat(group.isActive()).isTrue();
        verify(categoryRepository, never()).delete(any());
    }

    @Test
    void deleteKullanilanKategoriPasiflesir() {
        Category market = system(4L, "GROCERY", "Market", TransactionType.EXPENSE);
        when(categoryRepository.findSystemById(4L)).thenReturn(Optional.of(market));
        when(transactionRepository.existsByCategoryIdIncludingDeleted(4L)).thenReturn(true);

        assertThat(service.delete(ADMIN_ID, 4L)).isEqualTo(CategoryDeleteResponse.deactivated(4L));
        assertThat(market.isActive()).isFalse();
        verify(categoryRepository, never()).delete(any());
    }

    @Test
    void deleteKullanilmayanKategoriSilinir() {
        Category unused = system(30L, null, "Eğitim", TransactionType.EXPENSE);
        when(categoryRepository.findSystemById(30L)).thenReturn(Optional.of(unused));
        when(transactionRepository.existsByCategoryIdIncludingDeleted(30L)).thenReturn(false);

        assertThat(service.delete(ADMIN_ID, 30L)).isEqualTo(CategoryDeleteResponse.deleted(30L));
        verify(categoryRepository).delete(unused);
    }

    private static CategoryCreateRequest createRequest(String name) {
        return new CategoryCreateRequest(name, TransactionType.EXPENSE, "bi-book", "#0ea5e9");
    }

    private static Category system(Long id, String code, String name, TransactionType type) {
        Category category = Category.createSystem(name, type, "bi-tag", "#000000");
        ReflectionTestUtils.setField(category, "code", code);
        return withId(category, id);
    }

    private static Category withId(Category category, Long id) {
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }
}
