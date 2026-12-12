package com.cuzdan.group.repository;

import com.cuzdan.group.entity.GroupMember;
import com.cuzdan.group.entity.MemberStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** GroupMember kalıcılığı; sorgular ilgili alt görevlerde eklenir. */
public interface GroupMemberRepository extends JpaRepository<GroupMember, Long> {
    Optional<GroupMember> findByGroupIdAndUserId(Long groupId, Long userId);

    List<GroupMember> findByGroupIdAndStatusOrderByJoinedAt(Long groupId, MemberStatus status);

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
}
