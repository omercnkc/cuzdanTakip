package com.cuzdan.group.controller;

import com.cuzdan.common.security.CurrentUser;
import com.cuzdan.group.dto.request.InvitationRequest;
import com.cuzdan.group.dto.request.JoinGroupRequest;
import com.cuzdan.group.dto.response.GroupResponse;
import com.cuzdan.group.dto.response.InvitationResponse;
import com.cuzdan.group.service.InvitationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Davetler ve kod ile katılma (plan §8.3). Grup tarafı yalnızca OWNER; davet edilen tarafı davetin sahibi. */
@Tag(name = "Davetler", description = "E-posta davetleri ve kod ile katılma")
@RestController
@RequiredArgsConstructor
public class InvitationController {

    private final InvitationService invitationService;

    @Operation(summary = "E-posta ile davet et", description = "Yalnızca OWNER. 7 gün geçerli. Zaten üye 409 "
            + "GROUP_ALREADY_MEMBER; bekleyen davet var 409 INVITATION_ALREADY_PENDING. E-posta kayıtlı değilse de "
            + "davet oluşur; kullanıcı o e-postayla kayıt olunca davetlerinde görür.")
    @PostMapping("/api/groups/{groupId}/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    public InvitationResponse invite(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long groupId,
                                     @Valid @RequestBody InvitationRequest request) {
        return invitationService.invite(groupId, currentUser, request.email());
    }

    @Operation(summary = "Grubun bekleyen davetleri", description = "Yalnızca OWNER.")
    @GetMapping("/api/groups/{groupId}/invitations")
    public List<InvitationResponse> groupInvitations(@AuthenticationPrincipal CurrentUser currentUser,
                                                     @PathVariable Long groupId) {
        return invitationService.groupInvitations(groupId, currentUser.id());
    }

    @Operation(summary = "Daveti iptal et", description = "Yalnızca OWNER; yalnızca bekleyen davet (409).")
    @DeleteMapping("/api/groups/{groupId}/invitations/{invitationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long groupId,
                       @PathVariable Long invitationId) {
        invitationService.cancel(groupId, invitationId, currentUser.id());
    }

    @Operation(summary = "Davetlerim", description = "Süresi dolmamış bekleyen davetler, en yeni üstte.")
    @GetMapping("/api/invitations/me")
    public List<InvitationResponse> myInvitations(@AuthenticationPrincipal CurrentUser currentUser) {
        return invitationService.myInvitations(currentUser);
    }

    @Operation(summary = "Daveti kabul et", description = "Gruba üye olunur, yanıt grubun kendisi. Süresi dolmuş "
            + "410 INVITATION_EXPIRED; yanıtlanmış 409 INVITATION_NOT_PENDING; başkasının daveti 404.")
    @PostMapping("/api/invitations/{invitationId}/accept")
    public GroupResponse accept(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long invitationId) {
        return invitationService.accept(invitationId, currentUser);
    }

    @Operation(summary = "Daveti reddet")
    @PostMapping("/api/invitations/{invitationId}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reject(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long invitationId) {
        invitationService.reject(invitationId, currentUser);
    }

    @Operation(summary = "Kod ile katıl", description = "Büyük/küçük harf duyarsız. Geçersiz kod 404 "
            + "INVITE_CODE_INVALID; arşivli grup 409 GROUP_ARCHIVED; zaten üye 409 GROUP_ALREADY_MEMBER.")
    @PostMapping("/api/groups/join")
    public GroupResponse join(@AuthenticationPrincipal CurrentUser currentUser,
                              @Valid @RequestBody JoinGroupRequest request) {
        return invitationService.joinByCode(request.inviteCode(), currentUser);
    }
}
