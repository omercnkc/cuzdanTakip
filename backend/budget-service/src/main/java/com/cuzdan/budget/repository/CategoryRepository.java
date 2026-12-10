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

    // ---- Admin: yalnızca sistem kategorileri (user_id NULL) ----

    @Query("select c from Category c where c.userId is null order by c.type, c.name")
    List<Category> findSystem();

    @Query("select c from Category c where c.userId is null and c.id = :id")
    Optional<Category> findSystemById(@Param("id") Long id);

    /** Aynı tipte aynı adlı sistem kategorisi (turkish_ci: büyük/küçük harf duyarsız); UK gereği en fazla bir. */
    @Query("select c from Category c where c.userId is null and c.type = :type and c.name = :name")
    Optional<Category> findSystemByTypeAndName(@Param("type") TransactionType type, @Param("name") String name);
}
