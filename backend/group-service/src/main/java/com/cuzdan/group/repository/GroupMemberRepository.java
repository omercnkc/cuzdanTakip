package com.cuzdan.group.repository;

import com.cuzdan.group.entity.GroupMember;
import com.cuzdan.group.entity.MemberStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** GroupMember kalıcılığı; sorgular ilgili alt görevlerde eklenir. */
public interface GroupMemberRepository extends JpaRepository<GroupMember, Long> {
    Optional<GroupMember> findByGroupIdAndUserId(Long groupId, Long userId);

    List<GroupMember> findByGroupIdAndStatusOrderByJoinedAt(Long groupId, MemberStatus status);
}
