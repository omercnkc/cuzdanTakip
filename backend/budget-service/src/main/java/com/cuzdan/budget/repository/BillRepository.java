package com.cuzdan.budget.repository;

import com.cuzdan.budget.entity.Bill;
import com.cuzdan.budget.entity.BillStatus;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Kullanıcı sorguları; gecikme ve hatırlatma job'larının sorguları 3.8'de eklenir. */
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
}
