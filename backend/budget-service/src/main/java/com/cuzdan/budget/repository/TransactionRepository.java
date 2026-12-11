package com.cuzdan.budget.repository;

import com.cuzdan.budget.entity.Transaction;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** JPQL sorguları soft delete edilmiş kayıtları otomatik dışlar (Transaction üzerindeki @SQLRestriction). */
public interface TransactionRepository extends JpaRepository<Transaction, Long>,
        JpaSpecificationExecutor<Transaction>, TransactionTotalsRepository {

    /**
     * Filtreli sayfa (Faz 2.5). Kategori satır sorgusunda join ile birlikte gelir (N+1 yok);
     * entity graph count sorgusuna uygulanmaz. ManyToOne olduğu için sayfalama SQL'de (LIMIT) yapılır.
     */
    @Override
    @EntityGraph(attributePaths = "category")
    Page<Transaction> findAll(Specification<Transaction> spec, Pageable pageable);

    /**
     * Kullanıcının silinmemiş kaydı; başkasının ya da silinmiş kayıt için boş döner (→ 404).
     * Kategori aynı sorguda yüklenir: yanıttaki kategori özeti için ikinci sorgu atılmaz.
     */
    @EntityGraph(attributePaths = "category")
    Optional<Transaction> findByIdAndUserId(Long id, Long userId);
}
