package com.cuzdan.group.service;

import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.ResourceNotFoundException;
import com.cuzdan.common.security.CurrentUser;
import com.cuzdan.group.client.AuthUserSummary;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Üye satırı için ad/e-posta kopyası auth-service'ten (S2, Redis cache'li). 5.3'teki geçici JWT tabanlı
 * uygulamanın yerini aldı; UserDirectory'yi kullanan servisler değişmedi.
 */
@Component
@RequiredArgsConstructor
public class AuthUserDirectory implements UserDirectory {

    private final AuthUserService authUsers;

    /**
     * @throws com.cuzdan.common.exception.ServiceUnavailableException auth-service kapalı ve kullanıcı cache'te yok
     * @throws ResourceNotFoundException token geçerli ama kullanıcı auth-service'te yok (silinmiş)
     */
    @Override
    public UserSnapshot snapshotOf(CurrentUser user) {
        AuthUserSummary summary = authUsers.findByIds(List.of(user.id())).get(user.id());
        if (summary == null) {
            throw new ResourceNotFoundException(CommonErrorCode.RESOURCE_NOT_FOUND, "Kullanıcı");
        }
        return new UserSnapshot(summary.id(), summary.fullName(), summary.email());
    }
}
