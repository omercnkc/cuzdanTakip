package com.cuzdan.budget.repository;

import com.cuzdan.budget.entity.Bill;
import com.cuzdan.budget.entity.BillStatus;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Kullanıcı sorguları ve job sorguları (3.8, idx_bills_status_due). */
public interface BillRepository extends JpaRepository<Bill, Long> {

    /** Başkasının faturası için boş döner (servis 404 verir, varlığı sızdırılmaz). */
    @EntityGraph(attributePaths = "category")
    Optional<Bill> findByIdAndUserId(Long id, Long userId);

    /**
     * Durum sekmeleri ve tarih aralığı; boş parametre o koşulu devre dışı bırakır. Faturalar her ay birikir
     * (kullanıcı başına yılda onlarca), bu yüzden sayfalı. idx_bills_user_status_due indeksini kullanır.
     */
    @EntityGraph(attributePaths = "category")
    @Query("""
            select b from Bill b
            where b.userId = :userId
              and (:status is null or b.status = :status)
              and (:startDate is null or b.dueDate >= :startDate)
              and (:endDate is null or b.dueDate <= :endDate)
            """)
    Page<Bill> search(@Param("userId") Long userId, @Param("status") BillStatus status,
                      @Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate,
                      Pageable pageable);

    /** BillOverdueJob: son ödeme günü geçmiş, hâlâ bekleyen faturalar (her biri ayrı transaction'da işlenir). */
    @Query("""
            select b.id from Bill b
            where b.status = com.cuzdan.budget.entity.BillStatus.PENDING and b.dueDate < :today
            order by b.id
            """)
    List<Long> findIdsToMarkOverdue(@Param("today") LocalDate today);

    /**
     * Dashboard "yaklaşan ödemeler": ödenmemiş (bekleyen ya da gecikmiş) ve son günü verilen güne kadar olanlar,
     * en acil önce. Gecikmişlerin hepsi gelir: en çok onların görünmesi gerekir. Gece job'u henüz çalışmadıysa
     * günü geçmiş PENDING fatura da burada.
     */
    @EntityGraph(attributePaths = "category")
    @Query("""
            select b from Bill b
            where b.userId = :userId and b.status <> com.cuzdan.budget.entity.BillStatus.PAID and b.dueDate <= :until
            order by b.dueDate, b.id
            """)
    List<Bill> findUnpaidDueBy(@Param("userId") Long userId, @Param("until") LocalDate until);

    /** BillReminderJob: son ödeme günü verilen günlerden biri olan bekleyen faturalar. */
    @Query("""
            select b from Bill b
            where b.status = com.cuzdan.budget.entity.BillStatus.PENDING and b.dueDate in :dueDates
            order by b.dueDate, b.id
            """)
    List<Bill> findPendingDueOn(@Param("dueDates") Collection<LocalDate> dueDates);
}
