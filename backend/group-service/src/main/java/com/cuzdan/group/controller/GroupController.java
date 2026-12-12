package com.cuzdan.group.controller;

import com.cuzdan.common.security.CurrentUser;
import com.cuzdan.group.dto.request.GroupRequest;
import com.cuzdan.group.dto.request.TransferOwnershipRequest;
import com.cuzdan.group.dto.response.GroupResponse;
import com.cuzdan.group.dto.response.InviteCodeResponse;
import com.cuzdan.group.service.GroupService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Gruplar. Grup rolü (OWNER/MEMBER) token'da değil, her istekte veritabanından kontrol edilir.
 * Grup yok 404 GROUP_NOT_FOUND; üye değilsin 403 GROUP_NOT_MEMBER; sahip değilsin 403 GROUP_OWNER_REQUIRED;
 * arşivli grupta değişiklik 409 GROUP_ARCHIVED.
 */
@Tag(name = "Gruplar", description = "Ortak harcama grupları")
@RestController
@RequestMapping("/api/groups")
@RequiredArgsConstructor
public class GroupController {

    private final GroupService groupService;

    @Operation(summary = "Gruplarım", description = "Aktif üyesi olduğum gruplar ve her birinde benim bakiyem "
            + "(pozitif: alacaklı, negatif: borçlu). Önce aktif gruplar, en yeni üstte; arşivliler sonda.")
    @GetMapping
    public List<GroupResponse> myGroups(@AuthenticationPrincipal CurrentUser currentUser) {
        return groupService.myGroups(currentUser.id());
    }

    @Operation(summary = "Grup oluştur", description = "Oluşturan OWNER olur, davet kodu üretilir.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GroupResponse create(@AuthenticationPrincipal CurrentUser currentUser,
                                @Valid @RequestBody GroupRequest request) {
        return groupService.create(currentUser, request);
    }

    @Operation(summary = "Grup detayı", description = "Üyeler görür. inviteCode yalnızca OWNER'a dolu döner.")
    @GetMapping("/{id}")
    public GroupResponse detail(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id) {
        return groupService.detail(id, currentUser.id());
    }

    @Operation(summary = "Grubu düzenle", description = "Yalnızca OWNER: ad ve açıklama.")
    @PutMapping("/{id}")
    public GroupResponse update(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id,
                                @Valid @RequestBody GroupRequest request) {
        return groupService.update(id, currentUser.id(), request);
    }

    @Operation(summary = "Grubu arşivle", description = "Yalnızca OWNER. Onay bekleyen ödeme varsa 422 "
            + "GROUP_PENDING_SETTLEMENTS, bakiyesi 0 olmayan üye varsa 422 GROUP_BALANCE_NOT_ZERO. "
            + "Grup silinmez, salt okunur olur; bekleyen davetler iptal edilir.")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archive(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id) {
        groupService.archive(id, currentUser.id());
    }

    @Operation(summary = "Sahipliği devret", description = "Yalnızca OWNER; yeni sahip grubun aktif üyesi olmalı. "
            + "Yanıt isteği yapanın gözünden: artık MEMBER olduğu için inviteCode null.")
    @PatchMapping("/{id}/owner")
    public GroupResponse transferOwnership(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id,
                                           @Valid @RequestBody TransferOwnershipRequest request) {
        return groupService.transferOwnership(id, currentUser.id(), request.newOwnerId());
    }

    @Operation(summary = "Davet kodunu yenile", description = "Yalnızca OWNER. Eski kod hemen geçersiz olur.")
    @PostMapping("/{id}/invite-code/regenerate")
    public InviteCodeResponse regenerateInviteCode(@AuthenticationPrincipal CurrentUser currentUser,
                                                   @PathVariable Long id) {
        return groupService.regenerateInviteCode(id, currentUser.id());
    }
}
