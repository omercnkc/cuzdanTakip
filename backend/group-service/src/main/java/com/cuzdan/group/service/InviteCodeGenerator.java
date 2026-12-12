package com.cuzdan.group.service;

import com.cuzdan.group.repository.ExpenseGroupRepository;
import java.security.SecureRandom;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 8 karakterlik davet kodu üretir. Alfabe 32 karakter: büyük harfler ve rakamlar, karışan 0/O ve 1/I hariç
 * (V1 şemasındaki CHECK ile aynı küme). 32^8 ≈ 1,1 trilyon olasılık: tahminle bir grup bulmak pratikte imkânsız.
 * <p>
 * {@link SecureRandom}: kod gruba giriş anahtarıdır, {@code java.util.Random} gibi tahmin edilebilir bir üreteç
 * kullanılmaz. Çakışma çok düşük ihtimal ama yine de denetlenir; DB'deki UNIQUE son güvencedir.
 */
@Component
@RequiredArgsConstructor
public class InviteCodeGenerator {

    static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    static final int LENGTH = 8;
    private static final int MAX_ATTEMPTS = 10;

    private final SecureRandom random = new SecureRandom();
    private final ExpenseGroupRepository groupRepository;

    /** Hiçbir grupta kullanılmayan yeni bir kod. */
    public String generateUnique() {
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            String code = generate();
            if (!groupRepository.existsByInviteCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("Benzersiz davet kodu üretilemedi");
    }

    String generate() {
        char[] code = new char[LENGTH];
        for (int i = 0; i < LENGTH; i++) {
            code[i] = ALPHABET.charAt(random.nextInt(ALPHABET.length()));
        }
        return new String(code);
    }
}
