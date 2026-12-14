package com.cuzdan.auth.repository;

import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.entity.UserStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** E-posta parametreleri User.normalizeEmail ile normalleştirilmiş olarak verilmelidir. */
public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    /** Yalnızca id kolonu okunur (entity yüklenmez); duyuru dağıtımı için (plan §5.1 S5). */
    @Query("select u.id from User u where u.status = :status order by u.id")
    List<Long> findIdsByStatus(@Param("status") UserStatus status);

    /**
     * Aktif admin'leri satır kilidiyle okur (SELECT ... FOR UPDATE). Son admin kuralı (Faz 7.1) için: iki admin aynı
     * anda birbirinin rolünü kaldırırsa ya da birbirini engellerse, ikinci işlem birincinin commit'ini bekler ve
     * güncel sayıyı görür; sistem yöneticisiz kalmaz. Admin sayısı az olduğundan kilitlenen satır da azdır.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.role = com.cuzdan.auth.entity.Role.ADMIN "
            + "and u.status = com.cuzdan.auth.entity.UserStatus.ACTIVE order by u.id")
    List<User> lockActiveAdmins();

    long countByStatus(UserStatus status);

    /** Kayıt sayısı, [from, to) aralığı: admin paneli "bu ay yeni" kartı ve aylık kayıt grafiği (idx_users_created_at). */
    long countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(Instant from, Instant to);
}
