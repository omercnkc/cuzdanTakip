package com.cuzdan.budget.repository;

import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.TransactionType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    /**
     * Kullanıcının görebildiği tüm kategoriler (sistem + kendi, aktif + pasif).
     * Sıra: önce sistem kategorileri, sonra tip, sonra ad (kolon collation'ı utf8mb4_turkish_ci: Ç, Ğ, İ... doğru sıralanır).
     */
    @Query("""
            select c from Category c
            where c.userId is null or c.userId = :userId
            order by case when c.userId is null then 0 else 1 end, c.type, c.name
            """)
    List<Category> findVisibleTo(@Param("userId") Long userId);

    /** Kullanıcının görebildiği tek kategori; başkasının kategorisi için boş döner. */
    @Query("select c from Category c where c.id = :id and (c.userId is null or c.userId = :userId)")
    Optional<Category> findVisibleById(@Param("id") Long id, @Param("userId") Long userId);

    /**
     * Aynı tipte aynı adlı sistem ya da kullanıcı kategorisi. Karşılaştırma kolon collation'ıyla yapılır
     * (turkish_ci: büyük/küçük harf duyarsız). Kullanıcının kendi kaydı için en fazla bir sonuç olur (UK).
     */
    @Query("""
            select c from Category c
            where (c.userId is null or c.userId = :userId) and c.type = :type and c.name = :name
            """)
    List<Category> findSameName(@Param("userId") Long userId, @Param("type") TransactionType type,
                                @Param("name") String name);

    /**
     * Kategori herhangi bir kayıtta kullanılıyor mu: işlem (soft delete edilmişler dahil), abonelik, fatura
     * ya da bütçe. Dördü de category_id FK'sıyla kategoriyi gösterir; biri bile varsa fiziksel silme FK
     * hatası verir, kategori pasifleştirilmelidir. Native sorgu bilerek: Transaction'daki @SQLRestriction
     * silinmiş işlemleri gizlerdi. Her EXISTS ilk eşleşmede durur, OR kısa devre yapar (category_id
     * kolonlarının hepsinde FK indeksi var).
     */
    default boolean isInUse(Long categoryId) {
        return categoryUsageFlag(categoryId) == 1L;
    }

    /** MySQL boolean ifadeyi 0/1 döner. */
    @Query(value = """
            select exists(select 1 from transactions t where t.category_id = :categoryId)
                or exists(select 1 from subscriptions s where s.category_id = :categoryId)
                or exists(select 1 from bills b where b.category_id = :categoryId)
                or exists(select 1 from budgets g where g.category_id = :categoryId)
            """, nativeQuery = true)
    long categoryUsageFlag(@Param("categoryId") Long categoryId);

    /** Kodla bulunan sistem kategorisi (ör. GROUP_EXPENSE); admin adını değiştirse de kod sabit kalır. */
    @Query("select c from Category c where c.userId is null and c.code = :code")
    Optional<Category> findSystemByCode(@Param("code") String code);

    // ---- Admin: yalnızca sistem kategorileri (user_id NULL) ----

    @Query("select c from Category c where c.userId is null order by c.type, c.name")
    List<Category> findSystem();

    @Query("select c from Category c where c.userId is null and c.id = :id")
    Optional<Category> findSystemById(@Param("id") Long id);

    /** Aynı tipte aynı adlı sistem kategorisi (turkish_ci: büyük/küçük harf duyarsız); UK gereği en fazla bir. */
    @Query("select c from Category c where c.userId is null and c.type = :type and c.name = :name")
    Optional<Category> findSystemByTypeAndName(@Param("type") TransactionType type, @Param("name") String name);
}
