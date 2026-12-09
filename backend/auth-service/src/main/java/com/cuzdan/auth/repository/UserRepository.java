package com.cuzdan.auth.repository;

import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.entity.UserStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** E-posta parametreleri User.normalizeEmail ile normalleştirilmiş olarak verilmelidir. */
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    /** Yalnızca id kolonu okunur (entity yüklenmez); duyuru dağıtımı için (plan §5.1 S5). */
    @Query("select u.id from User u where u.status = :status order by u.id")
    List<Long> findIdsByStatus(@Param("status") UserStatus status);
}
