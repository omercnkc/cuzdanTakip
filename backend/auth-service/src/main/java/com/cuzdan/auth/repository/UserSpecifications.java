package com.cuzdan.auth.repository;

import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.entity.UserStatus;
import java.time.Instant;
import org.springframework.data.jpa.domain.Specification;

/**
 * Admin kullanıcı listesi filtreleri (plan §15). Her metot tek bir WHERE koşulu üretir; servis yalnızca dolu
 * filtreleri {@code Specification.allOf} ile birleştirir.
 */
public final class UserSpecifications {

    /** LIKE kaçış karakteri: aranan metindeki % ve _ joker değil düz karakter sayılır. */
    private static final char LIKE_ESCAPE = '\\';

    private UserSpecifications() {
    }

    /**
     * E-posta, ad veya soyad içinde geçen metin. Tablo utf8mb4_turkish_ci (ad/soyad büyük/küçük harf duyarsız);
     * e-posta utf8mb4_bin ama her zaman küçük harf saklanır, bu yüzden aranan metin de küçük harfe çevrilip
     * e-postayla karşılaştırılır.
     */
    public static Specification<User> matches(String search) {
        String text = search.trim();
        String pattern = "%" + escape(text) + "%";
        String emailPattern = "%" + escape(User.normalizeEmail(text)) + "%";
        return (root, query, cb) -> cb.or(
                cb.like(root.get("email"), emailPattern, LIKE_ESCAPE),
                cb.like(root.get("firstName"), pattern, LIKE_ESCAPE),
                cb.like(root.get("lastName"), pattern, LIKE_ESCAPE));
    }

    public static Specification<User> hasRole(Role role) {
        return (root, query, cb) -> cb.equal(root.get("role"), role);
    }

    public static Specification<User> hasStatus(UserStatus status) {
        return (root, query, cb) -> cb.equal(root.get("status"), status);
    }

    /** Dahil. */
    public static Specification<User> createdFrom(Instant from) {
        return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), from);
    }

    /** Hariç: çağıran "bitiş gününün ertesi gün 00:00"ı verir. */
    public static Specification<User> createdBefore(Instant before) {
        return (root, query, cb) -> cb.lessThan(root.get("createdAt"), before);
    }

    static String escape(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
