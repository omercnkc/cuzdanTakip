package com.cuzdan.group.repository;

import com.cuzdan.group.entity.GroupInvitation;

/** "Davetlerim" sorgusunun satırı: davet, grubun adı ve davet edenin üyelikteki adı (JPQL constructor expression). */
public record InvitationView(GroupInvitation invitation, String groupName, String inviterName) {
}
