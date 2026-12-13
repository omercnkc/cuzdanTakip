package com.cuzdan.group.repository;

import com.cuzdan.group.entity.Settlement;
import com.cuzdan.group.entity.SettlementStatus;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Settlement kalıcılığı. */
public interface SettlementRepository extends JpaRepository<Settlement, Long> {

    /** Arşivlemeden önce: onay bekleyen ödeme kalmamalı. */
    boolean existsByGroupIdAndStatus(Long groupId, SettlementStatus status);

    /** Üye ayrılmadan / çıkarılmadan önce: borçlu ya da alacaklı olduğu onay bekleyen ödeme var mı? */
    @Query("""
            select count(s) > 0 from Settlement s
            where s.group.id = :groupId and s.status = com.cuzdan.group.entity.SettlementStatus.PENDING
              and (s.fromUserId = :userId or s.toUserId = :userId)""")
    boolean existsPendingInvolving(@Param("groupId") Long groupId, @Param("userId") Long userId);

    /** Ödeme yalnızca URL'deki gruba aitse bulunur (başka grubun ödeme kimliği bu grubun adresiyle denenemez). */
    Optional<Settlement> findByIdAndGroupId(Long id, Long groupId);

    Page<Settlement> findByGroupId(Long groupId, Pageable pageable);

    Page<Settlement> findByGroupIdAndStatus(Long groupId, SettlementStatus status, Pageable pageable);

    /** Kullanıcının gönderdiği, onay bekleyen ödemelerin toplamı (onaylanınca borcundan düşecek). */
    @Query("""
            select coalesce(sum(s.amount), 0) from Settlement s
            where s.group.id = :groupId and s.fromUserId = :userId
              and s.status = com.cuzdan.group.entity.SettlementStatus.PENDING""")
    BigDecimal sumPendingFrom(@Param("groupId") Long groupId, @Param("userId") Long userId);

    /** Kullanıcıya gelen, onay bekleyen ödemelerin toplamı (onaylanınca alacağından düşecek). */
    @Query("""
            select coalesce(sum(s.amount), 0) from Settlement s
            where s.group.id = :groupId and s.toUserId = :userId
              and s.status = com.cuzdan.group.entity.SettlementStatus.PENDING""")
    BigDecimal sumPendingTo(@Param("groupId") Long groupId, @Param("userId") Long userId);

    /** Borç hatırlatma (5.12): {@link #sumPendingFrom}'un birden çok grup için tek sorguluk hali. */
    @Query("""
            select s.group.id as groupId, s.fromUserId as userId, sum(s.amount) as total from Settlement s
            where s.group.id in :groupIds and s.status = com.cuzdan.group.entity.SettlementStatus.PENDING
            group by s.group.id, s.fromUserId""")
    List<PendingTotal> sumPendingFromByGroup(@Param("groupIds") Collection<Long> groupIds);

    interface PendingTotal {
        Long getGroupId();

        Long getUserId();

        BigDecimal getTotal();
    }
}
