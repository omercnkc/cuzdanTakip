package com.cuzdan.group.repository;

import com.cuzdan.group.entity.GroupInvitation;
import com.cuzdan.group.entity.InvitationStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** GroupInvitation kalıcılığı; sorgular ilgili alt görevlerde eklenir. */
public interface GroupInvitationRepository extends JpaRepository<GroupInvitation, Long> {
    List<GroupInvitation> findByGroupIdAndStatus(Long groupId, InvitationStatus status);
}
