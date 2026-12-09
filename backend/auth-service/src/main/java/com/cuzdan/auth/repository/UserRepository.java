package com.cuzdan.auth.repository;

import com.cuzdan.auth.entity.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** E-posta parametreleri User.normalizeEmail ile normalleştirilmiş olarak verilmelidir. */
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);
}
