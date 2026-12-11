package com.cuzdan.budget.repository;

import com.cuzdan.budget.entity.Transaction;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.repository.ReportRows.CategoryTotal;
import com.cuzdan.budget.repository.ReportRows.DayTotal;
import com.cuzdan.budget.repository.ReportRows.MethodTotal;
import com.cuzdan.budget.repository.ReportRows.MonthTotal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Grafik verisi için GROUP BY sorguları (4.1). Hepsi tek sorgu ve kullanıcı + tarih aralığıyla süzülür
 * (idx_transactions_user_date). Silinmiş işlemler Transaction'daki @SQLRestriction ile dışarıda kalır.
 * Kaynak ayırt edilmez: elle girilen, abonelik, fatura ve grup kayıtlarının hepsi gelir/giderdir.
 */
public interface ReportRepository extends Repository<Transaction, Long> {

    /** Kategori başına toplam, büyükten küçüğe (eşitlikte ada göre: sıra kararlı). */
    @Query("""
            select c.id as categoryId, c.name as name, c.color as color, sum(t.amount) as total
            from Transaction t join t.category c
            where t.userId = :userId and t.type = :type and t.transactionDate between :start and :end
            group by c.id, c.name, c.color
            order by sum(t.amount) desc, c.name
            """)
    List<CategoryTotal> sumByCategory(@Param("userId") Long userId, @Param("type") TransactionType type,
                                      @Param("start") LocalDate start, @Param("end") LocalDate end);

    /** Ay ve tip başına toplam (gelir ve gider tek sorguda). Kaydı olmayan aylar sonuçta yoktur. */
    @Query("""
            select year(t.transactionDate) as year, month(t.transactionDate) as month, t.type as type,
                   sum(t.amount) as total
            from Transaction t
            where t.userId = :userId and t.transactionDate between :start and :end
            group by year(t.transactionDate), month(t.transactionDate), t.type
            """)
    List<MonthTotal> sumByMonth(@Param("userId") Long userId, @Param("start") LocalDate start,
                                @Param("end") LocalDate end);

    /** Gün başına gider toplamı. Gideri olmayan günler sonuçta yoktur. */
    @Query("""
            select t.transactionDate as day, sum(t.amount) as total
            from Transaction t
            where t.userId = :userId and t.type = com.cuzdan.budget.entity.TransactionType.EXPENSE
              and t.transactionDate between :start and :end
            group by t.transactionDate
            """)
    List<DayTotal> sumExpensesByDay(@Param("userId") Long userId, @Param("start") LocalDate start,
                                    @Param("end") LocalDate end);

    /** Ödeme yöntemi başına toplam; yöntemi girilmemişler null grubunda. */
    @Query("""
            select t.paymentMethod as method, sum(t.amount) as total
            from Transaction t
            where t.userId = :userId and t.type = :type and t.transactionDate between :start and :end
            group by t.paymentMethod
            order by sum(t.amount) desc
            """)
    List<MethodTotal> sumByPaymentMethod(@Param("userId") Long userId, @Param("type") TransactionType type,
                                         @Param("start") LocalDate start, @Param("end") LocalDate end);
}
