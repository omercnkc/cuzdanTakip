package com.cuzdan.group.repository;

import com.cuzdan.group.entity.GroupInvitation;
import com.cuzdan.group.entity.InvitationStatus;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** GroupInvitation kalıcılığı; sorgular ilgili alt görevlerde eklenir. */
public interface GroupInvitationRepository extends JpaRepository<GroupInvitation, Long> {
    List<GroupInvitation> findByGroupIdAndStatus(Long groupId, InvitationStatus status);

    /**
     * Grup arşivlenince bekleyen davetler iptal olur (kabul edilip arşivli gruba üye olunmasın). Toplu UPDATE
     * entity yüklemeden tek SQL'dir; bu yüzden JPA auditing çalışmaz, updated_at elle yazılır.
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            update GroupInvitation i
            set i.status = com.cuzdan.group.entity.InvitationStatus.CANCELLED, i.respondedAt = :now, i.updatedAt = :now
            where i.group.id = :groupId and i.status = com.cuzdan.group.entity.InvitationStatus.PENDING""")
    int cancelPending(@Param("groupId") Long groupId, @Param("now") Instant now);
}
