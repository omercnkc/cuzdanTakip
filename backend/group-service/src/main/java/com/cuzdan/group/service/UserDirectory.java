package com.cuzdan.group.service;

import com.cuzdan.common.security.CurrentUser;

/**
 * Üye satırına yazılacak ad/e-posta kopyasının kaynağı. 5.4'te auth-service'e Feign (S2) + Redis cache ile
 * giden gerçek uygulama gelecek; servisler yalnızca bu arayüzü bilir, değişim onlara dokunmaz.
 */
public interface UserDirectory {

    UserSnapshot snapshotOf(CurrentUser user);

    record UserSnapshot(Long id, String displayName, String email) {
    }
}
