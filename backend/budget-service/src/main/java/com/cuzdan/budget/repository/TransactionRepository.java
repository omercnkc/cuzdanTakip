package com.cuzdan.budget.repository;

import com.cuzdan.budget.entity.Transaction;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** JPQL sorguları soft delete edilmiş kayıtları otomatik dışlar (Transaction üzerindeki @SQLRestriction). */
public interface TransactionRepository extends JpaRepository<Transaction, Long>,
        JpaSpecificationExecutor<Transaction>, TransactionTotalsRepository {

    /**
     * Filtreli sayfa (Faz 2.5). Kategori satır sorgusunda join ile birlikte gelir (N+1 yok);
     * entity graph count sorgusuna uygulanmaz. ManyToOne olduğu için sayfalama SQL'de (LIMIT) yapılır.
     */
    @Override
    @EntityGraph(attributePaths = "category")
    Page<Transaction> findAll(Specification<Transaction> spec, Pageable pageable);

    /**
     * Kullanıcının silinmemiş kaydı; başkasının ya da silinmiş kayıt için boş döner (→ 404).
     * Kategori aynı sorguda yüklenir: yanıttaki kategori özeti için ikinci sorgu atılmaz.
     */
    @EntityGraph(attributePaths = "category")
    Optional<Transaction> findByIdAndUserId(Long id, Long userId);

    /**
     * Dashboard "son işlemler": en yeni işlem tarihi önce, aynı günde son eklenen önce (id artan sayı: eklenme
     * sırası). Sıralama idx_transactions_user_date ile aynı (InnoDB ikincil indekse id'yi de ekler): indeks geriye
     * okunur, 5 satırda durur. created_at ile sıralansaydı kullanıcının tüm işlemleri okunup sıralanırdı
     * (10.000 işlemde 38 ms → 0,4 ms; infra/perf/README.md).
     */
    @EntityGraph(attributePaths = "category")
    List<Transaction> findTop5ByUserIdOrderByTransactionDateDescIdDesc(Long userId);

    /**
     * Tarih aralığındaki giderlerin kategori bazında toplamı (bütçe durumu, 3.6 eşik kontrolü). Kaynak ayırt
     * edilmez: elle girilen, abonelik, fatura ve grup payı hepsi harcamadır. Silinmiş kayıtlar @SQLRestriction
     * ile dışarıda kalır. Tek sorgu: bütçe sayısından bağımsız. idx_transactions_user_date indeksini kullanır.
     */
    @Query("""
            select t.category.id as categoryId, sum(t.amount) as total from Transaction t
            where t.userId = :userId and t.type = com.cuzdan.budget.entity.TransactionType.EXPENSE
              and t.transactionDate between :start and :end
            group by t.category.id
            """)
    List<CategorySpend> sumExpensesByCategory(@Param("userId") Long userId, @Param("start") LocalDate start,
                                              @Param("end") LocalDate end);

    /**
     * Bir grup harcamasının yansıyan satırları, SİLİNMİŞLER DAHİL (6.4). Native sorgu @SQLRestriction'ı atlar:
     * sürüm kontrolü silinmiş satırların sürümünü de görmeli, geri eklenen katılımcının satırı geri getirilmeli.
     * Satırlar kilitlenir: aynı harcamanın iki olayı aynı anda işlenirse biri diğerini bekler.
     */
    @Query(value = """
            select * from transactions
            where source = 'GROUP' and source_ref_id = :expenseId
            order by user_id
            for update
            """, nativeQuery = true)
    List<Transaction> findGroupMirrorsForUpdate(@Param("expenseId") Long expenseId);

    /** S6 (admin paneli): ay içindeki kayıt sayısı; silinenler @SQLRestriction ile zaten sayılmaz. */
    long countByTransactionDateBetween(LocalDate start, LocalDate end);
}
