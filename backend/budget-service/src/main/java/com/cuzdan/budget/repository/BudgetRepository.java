package com.cuzdan.budget.repository;

import com.cuzdan.budget.entity.Budget;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Kullanıcı sorguları; eşik kontrolünün sorguları 3.6'da. */
public interface BudgetRepository extends JpaRepository<Budget, Long> {

    /** Başkasının bütçesi için boş döner (servis 404 verir, varlığı sızdırılmaz). */
    @EntityGraph(attributePaths = "category")
    Optional<Budget> findByIdAndUserId(Long id, Long userId);

    /**
     * O ayın bütçeleri: önce toplam bütçe, sonra kategori adına göre. Toplam bütçenin kategorisi olmadığı için
     * left join (inner join onu düşürürdü). idx_budgets_user_period indeksini kullanır.
     */
    @Query("""
            select b from Budget b left join fetch b.category c
            where b.userId = :userId and b.period = :period
            order by case when c.id is null then 0 else 1 end, c.name, b.id
            """)
    List<Budget> findByPeriod(@Param("userId") Long userId, @Param("period") LocalDate period);

    /** MonthlySummaryJob: o ayın tüm kullanıcılardaki bütçeleri (kategori aynı sorguda). */
    @Query("""
            select b from Budget b left join fetch b.category
            where b.period = :period
            order by b.userId, b.id
            """)
    List<Budget> findAllByPeriod(@Param("period") LocalDate period);

    /**
     * Eşik kontrolü için o ayın bütçeleri, satır kilidiyle (SELECT ... FOR UPDATE). Aynı kullanıcının iki gideri
     * aynı anda eklenirse ikinci kontrol birincinin commit'ini bekler ve güncel last_alert_level'ı görür; aynı
     * uyarı iki kez gönderilmez. Kilit sırası id'ye göre sabit (kilitlenme riskini azaltır).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select b from Budget b left join fetch b.category
            where b.userId = :userId and b.period = :period
            order by b.id
            """)
    List<Budget> findByPeriodForUpdate(@Param("userId") Long userId, @Param("period") LocalDate period);

    /**
     * Aynı ay ve kategori (categoryId null ise toplam) için bütçe var mı. DB'de uk_budgets_user_category_period
     * de aynı kuralı korur; bu ön kontrol anlaşılır bir 409 mesajı içindir.
     */
    @Query("""
            select count(b) > 0 from Budget b left join b.category c
            where b.userId = :userId and b.period = :period
              and ((:categoryId is null and c.id is null) or c.id = :categoryId)
            """)
    boolean existsFor(@Param("userId") Long userId, @Param("period") LocalDate period,
                      @Param("categoryId") Long categoryId);
}
