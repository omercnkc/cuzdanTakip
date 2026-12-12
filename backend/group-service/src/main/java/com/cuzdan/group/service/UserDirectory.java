package com.cuzdan.group.service;

import com.cuzdan.common.security.CurrentUser;

/**
 * Üye satırına yazılacak ad/e-posta kopyasının kaynağı. Uygulaması AuthUserDirectory: auth-service (Feign S2)
 * + Redis cache. Servisler yalnızca bu arayüzü bilir; kaynağın nasıl çalıştığı onlara sızmaz.
 */
public interface UserDirectory {

    UserSnapshot snapshotOf(CurrentUser user);

    record UserSnapshot(Long id, String displayName, String email) {
    }
}
