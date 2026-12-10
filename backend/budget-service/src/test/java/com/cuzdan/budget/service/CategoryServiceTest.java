package com.cuzdan.budget.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.budget.dto.request.CategoryCreateRequest;
import com.cuzdan.budget.dto.request.CategoryUpdateRequest;
import com.cuzdan.budget.dto.response.CategoryDeleteResponse;
import com.cuzdan.budget.dto.response.CategoryResponse;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.budget.mapper.CategoryMapper;
import com.cuzdan.budget.mapper.CategoryMapperImpl;
import com.cuzdan.budget.repository.CategoryRepository;
import com.cuzdan.budget.repository.TransactionRepository;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ForbiddenException;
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
class CategoryServiceTest {

    private static final Long USER_ID = 7L;
    private static final Long OTHER_USER_ID = 8L;

    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private TransactionRepository transactionRepository;
    @Mock
    private VisibleCategoriesCache visibleCategoriesCache;

    private final CategoryMapper categoryMapper = new CategoryMapperImpl();
    private CategoryService service;

    @BeforeEach
    void setUp() {
        service = new CategoryService(categoryRepository, transactionRepository, categoryMapper, visibleCategoriesCache);
    }

    // ---------- list ----------

    @Test
    void listTipVePasifFiltresiniUygular() {
        when(visibleCategoriesCache.findAll(USER_ID)).thenReturn(List.of(
                response(1L, "Maaş", TransactionType.INCOME, true, true),
                response(4L, "Market", TransactionType.EXPENSE, true, true),
                response(20L, "Kahve", TransactionType.EXPENSE, false, true),
                response(21L, "Eski", TransactionType.EXPENSE, false, false)));

        assertThat(service.list(USER_ID, TransactionType.EXPENSE, false)).extracting(CategoryResponse::id)
                .containsExactly(4L, 20L);
        assertThat(service.list(USER_ID, TransactionType.EXPENSE, true)).extracting(CategoryResponse::id)
                .containsExactly(4L, 20L, 21L);
        assertThat(service.list(USER_ID, null, false)).extracting(CategoryResponse::id)
                .containsExactly(1L, 4L, 20L);
    }

    // ---------- create ----------

    @Test
    void createYeniKategoriyiKirpilmisAdlaKaydeder() {
        when(categoryRepository.findSameName(USER_ID, TransactionType.EXPENSE, "Kahve")).thenReturn(List.of());
        when(categoryRepository.save(any(Category.class))).thenAnswer(inv -> withId(inv.getArgument(0), 30L));

        CategoryResponse result = service.create(USER_ID, createRequest("  Kahve  ", "#ff8800"));

        assertThat(result).isEqualTo(new CategoryResponse(30L, "Kahve", TransactionType.EXPENSE, "bi-cup-hot",
                "#FF8800", false, true));
    }

    @Test
    void createSistemKategorisiyleAyniAdda409() {
        when(categoryRepository.findSameName(USER_ID, TransactionType.EXPENSE, "Market"))
                .thenReturn(List.of(systemCategory(4L, "Market")));

        assertThatThrownBy(() -> service.create(USER_ID, createRequest("Market", "#000000")))
                .isInstanceOf(ConflictException.class)
                .satisfies(e -> assertThat(((BaseException) e).getErrorCode()).isEqualTo(BudgetErrorCode.CATEGORY_NAME_EXISTS));
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void createKendiAktifKategorisiyleAyniAdda409() {
        when(categoryRepository.findSameName(USER_ID, TransactionType.EXPENSE, "Kahve"))
                .thenReturn(List.of(userCategory(20L, USER_ID, "Kahve")));

        assertThatThrownBy(() -> service.create(USER_ID, createRequest("Kahve", "#000000")))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void createKendiPasifKategorisiniYenidenAktiflestirir() {
        Category inactive = userCategory(20L, USER_ID, "kahve");
        inactive.deactivate();
        when(categoryRepository.findSameName(USER_ID, TransactionType.EXPENSE, "Kahve")).thenReturn(List.of(inactive));

        CategoryResponse result = service.create(USER_ID, createRequest("Kahve", "#123abc"));

        assertThat(result.id()).isEqualTo(20L);
        assertThat(result.active()).isTrue();
        assertThat(result.name()).isEqualTo("Kahve");
        assertThat(result.color()).isEqualTo("#123ABC");
        verify(categoryRepository, never()).save(any());
    }

    // ---------- update ----------

    @Test
    void updateKendiKategorisiniGunceller() {
        Category own = userCategory(20L, USER_ID, "Kahve");
        when(categoryRepository.findVisibleById(20L, USER_ID)).thenReturn(Optional.of(own));
        when(categoryRepository.findSameName(USER_ID, TransactionType.EXPENSE, "Kafe")).thenReturn(List.of());

        CategoryResponse result = service.update(USER_ID, 20L, new CategoryUpdateRequest("Kafe", "bi-cup", "#abcdef"));

        assertThat(result.name()).isEqualTo("Kafe");
        assertThat(result.icon()).isEqualTo("bi-cup");
        assertThat(result.type()).isEqualTo(TransactionType.EXPENSE);
    }

    @Test
    void updateAyniAdinBuyukKucukHarfDegisikligineIzinVerir() {
        Category own = userCategory(20L, USER_ID, "kahve");
        when(categoryRepository.findVisibleById(20L, USER_ID)).thenReturn(Optional.of(own));
        // turkish_ci: "Kahve" kaydın kendisiyle eşleşir; bu çakışma sayılmaz
        when(categoryRepository.findSameName(USER_ID, TransactionType.EXPENSE, "Kahve")).thenReturn(List.of(own));

        assertThat(service.update(USER_ID, 20L, new CategoryUpdateRequest("Kahve", "bi-cup", "#abcdef")).name())
                .isEqualTo("Kahve");
    }

    @Test
    void updateBaskaKategorininAdinaGecilirse409() {
        Category own = userCategory(20L, USER_ID, "Kahve");
        when(categoryRepository.findVisibleById(20L, USER_ID)).thenReturn(Optional.of(own));
        when(categoryRepository.findSameName(USER_ID, TransactionType.EXPENSE, "Market"))
                .thenReturn(List.of(systemCategory(4L, "Market")));

        assertThatThrownBy(() -> service.update(USER_ID, 20L, new CategoryUpdateRequest("Market", "bi-cup", "#abcdef")))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void updateSistemKategorisinde403() {
        when(categoryRepository.findVisibleById(4L, USER_ID)).thenReturn(Optional.of(systemCategory(4L, "Market")));

        assertThatThrownBy(() -> service.update(USER_ID, 4L, new CategoryUpdateRequest("X", "bi-cup", "#abcdef")))
                .isInstanceOf(ForbiddenException.class)
                .satisfies(e -> assertThat(((BaseException) e).getErrorCode())
                        .isEqualTo(BudgetErrorCode.SYSTEM_CATEGORY_READ_ONLY));
    }

    @Test
    void updateBaskasininKategorisinde404() {
        // findVisibleById başka kullanıcının kategorisini döndürmez
        when(categoryRepository.findVisibleById(99L, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(USER_ID, 99L, new CategoryUpdateRequest("X", "bi-cup", "#abcdef")))
                .isInstanceOf(ResourceNotFoundException.class)
                .satisfies(e -> assertThat(((BaseException) e).getErrorCode()).isEqualTo(BudgetErrorCode.CATEGORY_NOT_FOUND));
    }

    // ---------- delete ----------

    @Test
    void deleteKullanilmayanKategoriyiSiler() {
        Category own = userCategory(20L, USER_ID, "Kahve");
        when(categoryRepository.findVisibleById(20L, USER_ID)).thenReturn(Optional.of(own));
        when(transactionRepository.existsByCategoryIdIncludingDeleted(20L)).thenReturn(false);

        assertThat(service.delete(USER_ID, 20L)).isEqualTo(CategoryDeleteResponse.deleted(20L));
        verify(categoryRepository).delete(own);
    }

    @Test
    void deleteKullanilanKategoriyiPasiflestirir() {
        Category own = userCategory(20L, USER_ID, "Kahve");
        when(categoryRepository.findVisibleById(20L, USER_ID)).thenReturn(Optional.of(own));
        when(transactionRepository.existsByCategoryIdIncludingDeleted(20L)).thenReturn(true);

        assertThat(service.delete(USER_ID, 20L)).isEqualTo(CategoryDeleteResponse.deactivated(20L));
        assertThat(own.isActive()).isFalse();
        verify(categoryRepository, never()).delete(any());
    }

    @Test
    void deleteSistemKategorisinde403() {
        when(categoryRepository.findVisibleById(4L, USER_ID)).thenReturn(Optional.of(systemCategory(4L, "Market")));

        assertThatThrownBy(() -> service.delete(USER_ID, 4L)).isInstanceOf(ForbiddenException.class);
        verify(categoryRepository, never()).delete(any());
    }

    // ---------- yardımcılar ----------

    private static CategoryCreateRequest createRequest(String name, String color) {
        return new CategoryCreateRequest(name, TransactionType.EXPENSE, "bi-cup-hot", color);
    }

    private static CategoryResponse response(Long id, String name, TransactionType type, boolean system, boolean active) {
        return new CategoryResponse(id, name, type, "bi-tag", "#000000", system, active);
    }

    private static Category userCategory(Long id, Long userId, String name) {
        return withId(Category.createForUser(userId, name, TransactionType.EXPENSE, "bi-tag", "#000000"), id);
    }

    /** Sistem kategorisi: userId null (uygulama kodu oluşturmaz, seed/admin oluşturur). */
    private static Category systemCategory(Long id, String name) {
        Category category = Category.createForUser(OTHER_USER_ID, name, TransactionType.EXPENSE, "bi-tag", "#000000");
        ReflectionTestUtils.setField(category, "userId", null);
        return withId(category, id);
    }

    private static Category withId(Category category, Long id) {
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }
}
