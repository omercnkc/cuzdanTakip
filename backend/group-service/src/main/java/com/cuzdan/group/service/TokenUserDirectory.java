package com.cuzdan.group.service;

import com.cuzdan.common.security.CurrentUser;
import org.springframework.stereotype.Component;

/**
 * Geçici uygulama (5.3): JWT'de ad yok, yalnızca e-posta var. Görünen ad e-postanın @ öncesi kısmı olur.
 * 5.4'te auth-service'ten gerçek ad soyad alan uygulamayla değiştirilecek; mevcut satırlar o zaman
 * {@code user.updated} olayıyla (Faz 6) düzelir.
 */
@Component
public class TokenUserDirectory implements UserDirectory {

    @Override
    public UserSnapshot snapshotOf(CurrentUser user) {
        String email = user.email();
        int at = email.indexOf('@');
        String displayName = at > 0 ? email.substring(0, at) : email;
        return new UserSnapshot(user.id(), displayName, email);
    }
}
