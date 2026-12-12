package com.cuzdan.group.controller;

import com.cuzdan.common.security.CurrentUser;
import com.cuzdan.group.dto.response.MemberResponse;
import com.cuzdan.group.service.MemberService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Grup üyeleri (plan §8.3). */
@Tag(name = "Üyeler", description = "Grup üyeleri, çıkarma ve ayrılma")
@RestController
@RequestMapping("/api/groups/{groupId}")
@RequiredArgsConstructor
public class MemberController {

    private final MemberService memberService;

    @Operation(summary = "Üyeler ve bakiyeleri", description = "Aktif üyeler; önce OWNER, sonra katılma sırası. "
            + "Bakiye pozitif: alacaklı, negatif: borçlu.")
    @GetMapping("/members")
    public List<MemberResponse> members(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long groupId) {
        return memberService.members(groupId, currentUser.id());
    }

    @Operation(summary = "Üyeyi çıkar", description = "Yalnızca OWNER. Üyenin bakiyesi 0 olmalı (422 "
            + "GROUP_BALANCE_NOT_ZERO) ve onay bekleyen ödemesi olmamalı (422 GROUP_PENDING_SETTLEMENTS). "
            + "Kendini çıkaramaz (422).")
    @DeleteMapping("/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long groupId,
                       @PathVariable Long userId) {
        memberService.remove(groupId, userId, currentUser.id());
    }

    @Operation(summary = "Gruptan ayrıl", description = "Bakiyen 0 olmalı ve onay bekleyen ödemen olmamalı. OWNER "
            + "önce sahipliği devretmeli (422 GROUP_OWNER_MUST_TRANSFER).")
    @PostMapping("/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long groupId) {
        memberService.leave(groupId, currentUser.id());
    }
}
