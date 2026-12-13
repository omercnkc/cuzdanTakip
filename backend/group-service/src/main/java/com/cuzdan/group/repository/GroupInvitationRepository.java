package com.cuzdan.group.repository;

import com.cuzdan.group.entity.GroupInvitation;
import com.cuzdan.group.entity.InvitationStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** GroupInvitation kalıcılığı. */
public interface GroupInvitationRepository extends JpaRepository<GroupInvitation, Long> {

    List<GroupInvitation> findByGroupIdAndStatus(Long groupId, InvitationStatus status);

    /** Grubun bekleyen davetleri (OWNER ekranı), en yeni üstte. */
    List<GroupInvitation> findByGroupIdAndStatusOrderByCreatedAtDesc(Long groupId, InvitationStatus status);

    Optional<GroupInvitation> findByIdAndGroupId(Long id, Long groupId);

    /** Aynı gruba aynı e-postaya bekleyen davet (şemada da UNIQUE: uk_group_invitations_pending). */
    Optional<GroupInvitation> findByGroupIdAndInviteeEmailAndStatus(Long groupId, String inviteeEmail,
                                                                    InvitationStatus status);

    /**
     * "Davetlerim": süresi dolmamış bekleyen davetler ve davet edenin adı. Kayıtsız bir e-postaya gönderilmiş
     * davet ({@code inviteeUserId} boş) e-postadan eşleşir: kullanıcı sonradan o e-postayla kayıt olmuştur.
     * <p>
     * {@code left join GroupMember m on ...}: ilişki tanımlı olmayan iki entity'yi ON koşuluyla birleştirme
     * (JPA 3.2 / Hibernate 6). {@code select new ...}: sonuç doğrudan bir record'a yazılır (constructor expression).
     */
    @Query("""
            select new com.cuzdan.group.repository.InvitationView(i, g.name, m.displayName)
            from GroupInvitation i join i.group g
            left join GroupMember m on m.group = g and m.userId = i.inviterId
            where i.status = com.cuzdan.group.entity.InvitationStatus.PENDING and i.expiresAt > :now
              and (i.inviteeUserId = :userId or (i.inviteeUserId is null and i.inviteeEmail = :email))
            order by i.createdAt desc, i.id desc""")
    List<InvitationView> findPendingFor(@Param("userId") Long userId, @Param("email") String email,
                                        @Param("now") Instant now);

    /** Kod ile katılan kullanıcının o gruba bekleyen davetleri (kabul edilmiş sayılır). */
    @Query("""
            select i from GroupInvitation i
            where i.group.id = :groupId and i.status = com.cuzdan.group.entity.InvitationStatus.PENDING
              and (i.inviteeUserId = :userId or (i.inviteeUserId is null and i.inviteeEmail = :email))""")
    List<GroupInvitation> findPendingInGroupFor(@Param("groupId") Long groupId, @Param("userId") Long userId,
                                                @Param("email") String email);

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

    /** Hesabı kapatılan kullanıcıya gönderilmiş bekleyen davetler iptal (6.5): artık kabul edemez. */
    @Modifying(flushAutomatically = true)
    @Query("""
            update GroupInvitation i
            set i.status = com.cuzdan.group.entity.InvitationStatus.CANCELLED, i.respondedAt = :now, i.updatedAt = :now
            where i.inviteeUserId = :userId and i.status = com.cuzdan.group.entity.InvitationStatus.PENDING""")
    int cancelPendingForInvitee(@Param("userId") Long userId, @Param("now") Instant now);

    /** InvitationExpiryJob: süresi geçmiş bekleyenler tek UPDATE ile EXPIRED (idx_group_invitations_status_expires). */
    @Modifying
    @Query("""
            update GroupInvitation i
            set i.status = com.cuzdan.group.entity.InvitationStatus.EXPIRED, i.respondedAt = :now, i.updatedAt = :now
            where i.status = com.cuzdan.group.entity.InvitationStatus.PENDING and i.expiresAt <= :now""")
    int expirePending(@Param("now") Instant now);
}
