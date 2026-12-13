package com.cuzdan.group.repository;

import com.cuzdan.group.entity.GroupMember;
import com.cuzdan.group.entity.MemberStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** GroupMember kalıcılığı; sorgular ilgili alt görevlerde eklenir. */
public interface GroupMemberRepository extends JpaRepository<GroupMember, Long> {
    Optional<GroupMember> findByGroupIdAndUserId(Long groupId, Long userId);

    List<GroupMember> findByGroupIdAndStatusOrderByJoinedAt(Long groupId, MemberStatus status);

    /** Kullanıcının tüm üyelik satırları (her durum): user.updated ad/e-posta kopyalarını tazeler (6.5). */
    List<GroupMember> findByUserId(Long userId);

    /** Kullanıcının aktif üyelikleri, grupları ile; grup id sırasıyla (kilitler hep aynı sırada alınsın, 6.5). */
    @Query("""
            select m from GroupMember m join fetch m.group g
            where m.userId = :userId and m.status = com.cuzdan.group.entity.MemberStatus.ACTIVE
            order by g.id""")
    List<GroupMember> findActiveByUserIdWithGroup(@Param("userId") Long userId);

    /** Grubun tüm üyelikleri (ayrılmışlar dahil): harcamalarda ödeyen/paylaşan adları için. */
    List<GroupMember> findByGroupId(Long groupId);

    /** Birden çok grubun üyelikleri (özet: kişi adları); "IN ()" boş listeyle çağrılmamalı. */
    List<GroupMember> findByGroupIdIn(Collection<Long> groupIds);

    /** Davet öncesi: bu e-posta grupta aktif üye mi? (kopya e-posta; auth-service'teki id ile ayrıca bakılır) */
    boolean existsByGroupIdAndEmailAndStatus(Long groupId, String email, MemberStatus status);

    /**
     * Yetki kontrolünün sorgusu (GroupAccessService): aktif üyelik ve grubu tek SQL'de gelir. {@code join fetch}
     * olmasaydı LAZY grup, işlem kapandıktan sonra erişildiğinde LazyInitializationException verirdi.
     * LEFT / USER_PASSIVE üyelikler bulunmaz: yetki açısından üye değildirler.
     */
    @Query("""
            select m from GroupMember m join fetch m.group
            where m.group.id = :groupId and m.userId = :userId
              and m.status = com.cuzdan.group.entity.MemberStatus.ACTIVE""")
    Optional<GroupMember> findActiveWithGroup(@Param("groupId") Long groupId, @Param("userId") Long userId);

    /** "Gruplarım": aktif üyeliklerim ve grupları; önce aktif gruplar, her biri içinde en yeni grup üstte. */
    @Query("""
            select m from GroupMember m join fetch m.group g
            where m.userId = :userId and m.status = com.cuzdan.group.entity.MemberStatus.ACTIVE
            order by case when g.status = com.cuzdan.group.entity.GroupStatus.ACTIVE then 0 else 1 end,
                     g.createdAt desc, g.id desc""")
    List<GroupMember> findMyMemberships(@Param("userId") Long userId);

    /** Grup başına aktif üye sayısı; liste için N sorgu yerine tek GROUP BY. */
    @Query("""
            select m.group.id as groupId, count(m) as memberCount from GroupMember m
            where m.group.id in :groupIds and m.status = com.cuzdan.group.entity.MemberStatus.ACTIVE
            group by m.group.id""")
    List<MemberCount> countActiveMembers(@Param("groupIds") Collection<Long> groupIds);

    /** Borç hatırlatma (5.12): gruplardaki aktif üyelerin (grup, kullanıcı) çiftleri. */
    @Query("""
            select m.group.id as groupId, m.userId as userId from GroupMember m
            where m.group.id in :groupIds and m.status = com.cuzdan.group.entity.MemberStatus.ACTIVE""")
    List<MemberRef> findActiveMemberRefs(@Param("groupIds") Collection<Long> groupIds);

    interface MemberRef {
        Long getGroupId();

        Long getUserId();
    }

    /** JPQL'deki takma adlarla (as groupId) eşleşen arayüz projeksiyonu: Spring Data uygulamasını üretir. */
    interface MemberCount {
        Long getGroupId();

        long getMemberCount();
    }
}
