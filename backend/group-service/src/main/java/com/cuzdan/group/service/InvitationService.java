package com.cuzdan.group.service;

import static com.cuzdan.group.exception.GroupErrorCode.GROUP_ALREADY_MEMBER;
import static com.cuzdan.group.exception.GroupErrorCode.GROUP_ARCHIVED;
import static com.cuzdan.group.exception.GroupErrorCode.INVITATION_ALREADY_PENDING;
import static com.cuzdan.group.exception.GroupErrorCode.INVITATION_EXPIRED;
import static com.cuzdan.group.exception.GroupErrorCode.INVITATION_NOT_FOUND;
import static com.cuzdan.group.exception.GroupErrorCode.INVITATION_NOT_PENDING;
import static com.cuzdan.group.exception.GroupErrorCode.INVITE_CODE_INVALID;

import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import com.cuzdan.common.security.CurrentUser;
import com.cuzdan.group.client.AuthUserSummary;
import com.cuzdan.group.dto.response.GroupResponse;
import com.cuzdan.group.dto.response.InvitationResponse;
import com.cuzdan.group.entity.ExpenseGroup;
import com.cuzdan.group.entity.GroupInvitation;
import com.cuzdan.group.entity.GroupMember;
import com.cuzdan.group.entity.InvitationStatus;
import com.cuzdan.group.entity.MemberRole;
import com.cuzdan.group.entity.MemberStatus;
import com.cuzdan.group.event.GroupMemberInvitedEvent;
import com.cuzdan.group.event.GroupMemberJoinedEvent;
import com.cuzdan.group.repository.ExpenseGroupRepository;
import com.cuzdan.group.repository.GroupInvitationRepository;
import com.cuzdan.group.repository.GroupMemberRepository;
import com.cuzdan.group.service.UserDirectory.UserSnapshot;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Davetler ve katılma (plan §8.3): e-posta daveti (yalnızca OWNER), davetlerim, kabul / ret, iptal, kod ile katılma.
 * <p>
 * Kayıtsız bir e-postaya gönderilen davet {@code invitee_user_id = null} kalır; kullanıcı o e-postayla kayıt olup
 * giriş yaptığında "davetlerim" e-postadan eşleştirir, kabul/ret anında kullanıcı id'si yazılır.
 * E-postalar her yerde {@code Locale.ROOT} ile küçültülür (Türkçe yerelde "I".toLowerCase() "ı" olurdu).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InvitationService {

    /** Plan §7.3: davetler 7 gün geçerli. */
    static final Duration INVITATION_TTL = Duration.ofDays(7);

    private final ExpenseGroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final GroupInvitationRepository invitationRepository;
    private final GroupAccessService access;
    private final GroupService groupService;
    private final AuthUserService authUsers;
    private final UserDirectory userDirectory;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    // ---------- grup sahibi ----------

    /**
     * E-posta ile davet. Kontroller: zaten aktif üye (409), bekleyen davet var (409; süresi geçmiş bekleyen davet
     * önce EXPIRED yapılıp yenisi oluşturulur). E-postanın kayıtlı olup olmadığı auth-service'e sorulur (S1);
     * auth-service kapalıysa davet yine oluşur, eşleşme e-postadan yapılır.
     */
    @Transactional
    public InvitationResponse invite(Long groupId, CurrentUser user, String rawEmail) {
        GroupMember owner = access.requireOwner(groupId, user.id());
        ExpenseGroup group = owner.getGroup();
        String email = normalizeEmail(rawEmail);
        Instant now = clock.instant();

        if (memberRepository.existsByGroupIdAndEmailAndStatus(groupId, email, MemberStatus.ACTIVE)) {
            throw new ConflictException(GROUP_ALREADY_MEMBER);
        }
        Optional<GroupInvitation> pending =
                invitationRepository.findByGroupIdAndInviteeEmailAndStatus(groupId, email, InvitationStatus.PENDING);
        if (pending.isPresent()) {
            if (!pending.get().isExpired(now)) {
                throw new ConflictException(INVITATION_ALREADY_PENDING);
            }
            // Job henüz çalışmadı; UNIQUE(group, pending_email) yeni daveti engellemesin diye önce kapatılır
            pending.get().expire(now);
            invitationRepository.flush();
        }

        Long inviteeUserId = authUsers.findByEmail(email).map(AuthUserSummary::id).orElse(null);
        if (inviteeUserId != null && memberRepository.findByGroupIdAndUserId(groupId, inviteeUserId)
                .filter(GroupMember::isActive).isPresent()) {
            throw new ConflictException(GROUP_ALREADY_MEMBER); // üyelikteki e-posta kopyası eskiyse
        }

        GroupInvitation invitation = invitationRepository.save(
                new GroupInvitation(group, user.id(), email, inviteeUserId, now.plus(INVITATION_TTL)));
        events.publishEvent(new GroupMemberInvitedEvent(invitation.getId(), groupId, group.getName(), user.id(),
                email, inviteeUserId));
        log.info("Davet gönderildi: groupId={}, invitationId={}, kayıtlı={}", groupId, invitation.getId(),
                inviteeUserId != null);
        return toResponse(invitation, group.getName(), owner.getDisplayName());
    }

    @Transactional(readOnly = true)
    public List<InvitationResponse> groupInvitations(Long groupId, Long userId) {
        GroupMember owner = access.requireOwner(groupId, userId);
        String groupName = owner.getGroup().getName();
        return invitationRepository.findByGroupIdAndStatusOrderByCreatedAtDesc(groupId, InvitationStatus.PENDING)
                .stream()
                .map(i -> toResponse(i, groupName, owner.getDisplayName()))
                .toList();
    }

    /** Bekleyen daveti geri çeker (satır silinmez, CANCELLED olur). */
    @Transactional
    public void cancel(Long groupId, Long invitationId, Long userId) {
        access.requireOwner(groupId, userId);
        GroupInvitation invitation = invitationRepository.findByIdAndGroupId(invitationId, groupId)
                .orElseThrow(() -> new ResourceNotFoundException(INVITATION_NOT_FOUND));
        if (!invitation.isPending()) {
            throw new ConflictException(INVITATION_NOT_PENDING);
        }
        invitation.cancel(clock.instant());
    }

    // ---------- davet edilen ----------

    /** Süresi dolmamış bekleyen davetlerim. */
    @Transactional(readOnly = true)
    public List<InvitationResponse> myInvitations(CurrentUser user) {
        return invitationRepository.findPendingFor(user.id(), normalizeEmail(user.email()), clock.instant()).stream()
                .map(v -> toResponse(v.invitation(), v.groupName(), v.inviterName()))
                .toList();
    }

    /** Kabul: üye olunur (ayrılmış üye aynı satırla geri döner). Zaten üyeyse davet yine kabul sayılır. */
    @Transactional
    public GroupResponse accept(Long invitationId, CurrentUser user) {
        Instant now = clock.instant();
        GroupInvitation invitation = respondable(invitationId, user, now);
        ExpenseGroup group = invitation.getGroup();
        if (!group.isActive()) {
            throw new ConflictException(GROUP_ARCHIVED);
        }
        GroupMember member = join(group, user, now, GroupMemberJoinedEvent.VIA_INVITATION);
        invitation.accept(user.id(), now);
        return groupService.describe(member);
    }

    @Transactional
    public void reject(Long invitationId, CurrentUser user) {
        Instant now = clock.instant();
        respondable(invitationId, user, now).reject(user.id(), now);
    }

    /**
     * Kod ile katılma. Kod büyük/küçük harf duyarsız girilebilir. Aynı gruba bekleyen davetim varsa kabul edilmiş
     * sayılır (davet listesinde asılı kalmasın).
     */
    @Transactional
    public GroupResponse joinByCode(String rawCode, CurrentUser user) {
        String code = rawCode.strip().toUpperCase(Locale.ROOT);
        ExpenseGroup group = groupRepository.findByInviteCode(code)
                .orElseThrow(() -> new ResourceNotFoundException(INVITE_CODE_INVALID));
        if (!group.isActive()) {
            throw new ConflictException(GROUP_ARCHIVED);
        }
        if (memberRepository.findByGroupIdAndUserId(group.getId(), user.id()).filter(GroupMember::isActive).isPresent()) {
            throw new ConflictException(GROUP_ALREADY_MEMBER);
        }
        Instant now = clock.instant();
        GroupMember member = join(group, user, now, GroupMemberJoinedEvent.VIA_INVITE_CODE);
        invitationRepository.findPendingInGroupFor(group.getId(), user.id(), normalizeEmail(user.email()))
                .forEach(i -> i.accept(user.id(), now));
        return groupService.describe(member);
    }

    // ---------- yardımcılar ----------

    /**
     * Yanıtlanabilir davet: bana gönderilmiş (değilse 404 – başkasının davetinin varlığı sızdırılmaz), bekliyor
     * (409) ve süresi dolmamış (410).
     */
    private GroupInvitation respondable(Long invitationId, CurrentUser user, Instant now) {
        GroupInvitation invitation = invitationRepository.findById(invitationId)
                .filter(i -> i.isAddressedTo(user.id(), normalizeEmail(user.email())))
                .orElseThrow(() -> new ResourceNotFoundException(INVITATION_NOT_FOUND));
        if (!invitation.isPending()) {
            throw new ConflictException(INVITATION_NOT_PENDING);
        }
        if (invitation.isExpired(now)) {
            throw new BaseException(INVITATION_EXPIRED);
        }
        return invitation;
    }

    /** Olayın alıcıları: katılan hariç aktif üyeler (katılma sırasıyla). */
    private List<Long> otherActiveMemberIds(Long groupId, Long userId) {
        return memberRepository.findByGroupIdAndStatusOrderByJoinedAt(groupId, MemberStatus.ACTIVE).stream()
                .map(GroupMember::getUserId)
                .filter(id -> !id.equals(userId))
                .toList();
    }

    /** Üyelik oluşturur ya da ayrılmış üyeliği etkinleştirir; ad/e-posta auth-service'ten (S2, cache'li). */
    private GroupMember join(ExpenseGroup group, CurrentUser user, Instant now, String via) {
        Optional<GroupMember> existing = memberRepository.findByGroupIdAndUserId(group.getId(), user.id());
        if (existing.isPresent() && existing.get().isActive()) {
            return existing.get();
        }
        UserSnapshot me = userDirectory.snapshotOf(user);
        GroupMember member;
        if (existing.isPresent()) {
            member = existing.get();
            member.rejoin(me.displayName(), me.email(), now);
        } else {
            member = memberRepository.save(new GroupMember(group, user.id(), MemberRole.MEMBER, me.displayName(),
                    me.email(), now));
        }
        events.publishEvent(new GroupMemberJoinedEvent(group.getId(), group.getName(), user.id(), me.displayName(), via,
                otherActiveMemberIds(group.getId(), user.id())));
        log.info("Gruba katıldı: groupId={}, userId={}, yol={}", group.getId(), user.id(), via);
        return member;
    }

    static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private static InvitationResponse toResponse(GroupInvitation i, String groupName, String inviterName) {
        return new InvitationResponse(i.getId(), i.getGroup().getId(), groupName, inviterName, i.getInviteeEmail(),
                i.getInviteeUserId() != null, i.getStatus(), i.getExpiresAt(), i.getCreatedAt());
    }
}
