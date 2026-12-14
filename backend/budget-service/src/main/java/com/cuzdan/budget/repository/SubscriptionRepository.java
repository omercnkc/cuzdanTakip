package com.cuzdan.budget.repository;

import com.cuzdan.budget.entity.Subscription;
import com.cuzdan.budget.entity.SubscriptionStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Kullanıcı sorguları ve job sorguları (3.8, idx_subscriptions_status_next). */
public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {

    /** Başkasının aboneliği için boş döner (servis 404 verir, varlığı sızdırılmaz). */
    @EntityGraph(attributePaths = "category")
    Optional<Subscription> findByIdAndUserId(Long id, Long userId);

    /**
     * Kullanıcının tüm abonelikleri, en yakın ödeme önce. Kişi başı en fazla birkaç düzine kayıt (plan §15):
     * sayfalama yok, toplamlar ve durum filtresi bu tek sorgunun sonucundan hesaplanır.
     */
    @EntityGraph(attributePaths = "category")
    List<Subscription> findByUserIdOrderByNextBillingDateAscIdAsc(Long userId);

    /**
     * Verilen güne kadar yenilenecek aktif abonelikler. Bitiş tarihinden sonraya düşen yenileme gösterilmez
     * (o ödeme hiç olmayacak). Her abonelik için yalnızca sıradaki ödeme döner.
     */
    @Query("""
            select s from Subscription s join fetch s.category
            where s.userId = :userId and s.status = :status and s.nextBillingDate <= :until
              and (s.endDate is null or s.nextBillingDate <= s.endDate)
            order by s.nextBillingDate, s.id
            """)
    List<Subscription> findUpcoming(@Param("userId") Long userId, @Param("status") SubscriptionStatus status,
                                    @Param("until") LocalDate until);

    /**
     * SubscriptionChargeJob: tüm kullanıcılarda ödemesi gelmiş ya da bitiş tarihi geçmiş aktif abonelikler.
     * Yalnızca id: her abonelik kendi transaction'ında yeniden okunup işlenir (biri hata verirse diğerleri sürer).
     */
    @Query("""
            select s.id from Subscription s
            where s.status = com.cuzdan.budget.entity.SubscriptionStatus.ACTIVE
              and (s.nextBillingDate <= :today or s.endDate < :today)
            order by s.id
            """)
    List<Long> findIdsToCharge(@Param("today") LocalDate today);

    /** SubscriptionReminderJob: sıradaki ödemesi verilen aralıkta olan aktif abonelikler (gün farkı serviste). */
    @Query("""
            select s from Subscription s
            where s.status = com.cuzdan.budget.entity.SubscriptionStatus.ACTIVE
              and s.nextBillingDate between :from and :to
            order by s.nextBillingDate, s.id
            """)
    List<Subscription> findActiveBillingBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    /** S6 (admin paneli). */
    long countByStatus(SubscriptionStatus status);
}
