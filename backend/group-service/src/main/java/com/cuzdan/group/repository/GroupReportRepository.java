package com.cuzdan.group.repository;

import com.cuzdan.group.entity.ExpenseCategory;
import com.cuzdan.group.entity.GroupExpense;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Grup grafiklerinin toplama sorguları (plan §8.3 "Grup raporları"). Hepsi silinmemiş harcamalar ve
 * {@code [start, end]} tarih aralığı (iki uç dahil) üzerinden; GROUP BY veritabanında yapılır, Java'ya yalnızca
 * özet satırlar gelir.
 */
public interface GroupReportRepository extends Repository<GroupExpense, Long> {

    @Query("""
            select e.category as category, sum(e.amount) as total from GroupExpense e
            where e.group.id = :groupId and e.deletedAt is null and e.expenseDate between :start and :end
            group by e.category""")
    List<CategoryTotal> sumByCategory(@Param("groupId") Long groupId, @Param("start") LocalDate start,
                                      @Param("end") LocalDate end);

    @Query("""
            select e.paidByUserId as userId, sum(e.amount) as total from GroupExpense e
            where e.group.id = :groupId and e.deletedAt is null and e.expenseDate between :start and :end
            group by e.paidByUserId""")
    List<UserTotal> sumPaidByUser(@Param("groupId") Long groupId, @Param("start") LocalDate start,
                                  @Param("end") LocalDate end);

    @Query("""
            select s.userId as userId, sum(s.shareAmount) as total from ExpenseShare s join s.expense e
            where e.group.id = :groupId and e.deletedAt is null and e.expenseDate between :start and :end
            group by s.userId""")
    List<UserTotal> sumSharesByUser(@Param("groupId") Long groupId, @Param("start") LocalDate start,
                                    @Param("end") LocalDate end);

    /** year() / month(): Hibernate'in taşınabilir tarih fonksiyonları (MySQL'de YEAR()/MONTH() olur). */
    @Query("""
            select year(e.expenseDate) as year, month(e.expenseDate) as month, sum(e.amount) as total
            from GroupExpense e
            where e.group.id = :groupId and e.deletedAt is null and e.expenseDate between :start and :end
            group by year(e.expenseDate), month(e.expenseDate)""")
    List<MonthTotal> sumByMonth(@Param("groupId") Long groupId, @Param("start") LocalDate start,
                                @Param("end") LocalDate end);

    interface CategoryTotal {
        ExpenseCategory getCategory();

        BigDecimal getTotal();
    }

    interface UserTotal {
        Long getUserId();

        BigDecimal getTotal();
    }

    interface MonthTotal {
        Integer getYear();

        Integer getMonth();

        BigDecimal getTotal();
    }
}
