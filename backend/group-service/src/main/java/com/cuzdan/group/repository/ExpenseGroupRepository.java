package com.cuzdan.group.repository;

import com.cuzdan.group.entity.ExpenseGroup;
import com.cuzdan.group.entity.GroupStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** ExpenseGroup kalıcılığı; sorgular ilgili alt görevlerde eklenir. */
public interface ExpenseGroupRepository extends JpaRepository<ExpenseGroup, Long> {
    /** Kod ile katılma (5.5). */
    Optional<ExpenseGroup> findByInviteCode(String inviteCode);

    boolean existsByInviteCode(String inviteCode);

    /** Admin istatistiği (5.11). */
    long countByStatus(GroupStatus status);

    /**
     * Borç hatırlatma job'u (5.12): kimliği {@code afterId}'den büyük ilk {@code limit} aktif grup. Keyset sayfalama:
     * OFFSET'in aksine kaçıncı parçada olunursa olunsun index'ten doğrudan başlar ve iş sürerken eklenen/arşivlenen
     * gruplar satır kaydırmaz. Entity değil projeksiyon: yalnızca gereken alanlar, persistence context şişmez.
     */
    @Query("""
            select g.id as id, g.name as name, g.currency as currency from ExpenseGroup g
            where g.status = com.cuzdan.group.entity.GroupStatus.ACTIVE and g.id > :afterId
            order by g.id""")
    List<GroupRef> findActiveAfter(@Param("afterId") long afterId, Limit limit);

    interface GroupRef {
        Long getId();

        String getName();

        String getCurrency();
    }
}
