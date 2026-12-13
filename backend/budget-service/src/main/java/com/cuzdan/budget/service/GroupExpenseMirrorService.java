package com.cuzdan.budget.service;

import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.SystemCategoryCodes;
import com.cuzdan.budget.entity.Transaction;
import com.cuzdan.budget.messaging.GroupExpenseMessages.GroupExpenseSnapshot;
import com.cuzdan.budget.messaging.GroupExpenseMessages.Share;
import com.cuzdan.budget.repository.CategoryRepository;
import com.cuzdan.budget.repository.TransactionRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Grup harcamasındaki payları kişisel gider olarak yansıtır (6.4, plan §5.2 A7–A9, karar K4). Her katılımcı için
 * harcama başına TEK satır tutulur ({@code source=GROUP, source_ref_id=expenseId}, kategori "Grup Harcaması"):
 * oluşturma ve güncelleme bu satırları olaydaki paylarla eşitler, silme hepsini siler.
 *
 * <p><b>Sürüm kontrolü:</b> satırlar harcamanın @Version'ını saklar; kendisinden eski ya da aynı sürümlü olay
 * uygulanmaz. Silinince sürüm {@link Long#MAX_VALUE} olur: sonradan gelen eski bir güncelleme kaydı geri getiremez.
 *
 * <p>Etkilenen her kullanıcının önbelleği silinir ve bütçe eşiği eski + yeni tarihler için kontrol edilir: grup
 * payı da harcamadır, bütçeyi aşarsa {@code budget.threshold.exceeded} yayınlanır. Çağıran işlemin (idempotent
 * tüketici) içinde çalışır.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GroupExpenseMirrorService {

    static final long DELETED_VERSION = Long.MAX_VALUE;
    private static final int DESCRIPTION_MAX = 255;

    private final TransactionRepository transactionRepository;
    private final CategoryRepository categoryRepository;
    private final BudgetThresholdChecker budgetThresholdChecker;
    private final UserCacheEvictor userCaches;
    private final Clock clock;

    /** Harcamanın bu sürümdeki paylarını yansıtır. @return uygulandıysa true, eski sürümse false */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean sync(GroupExpenseSnapshot expense) {
        List<Transaction> rows = transactionRepository.findGroupMirrorsForUpdate(expense.expenseId());
        long current = currentVersion(rows);
        if (expense.version() <= current) {
            log.info("Grup harcaması olayı eski, uygulanmadı: expenseId={} olaySürümü={} kayıtlıSürüm={}",
                    expense.expenseId(), expense.version(), current == DELETED_VERSION ? "silindi" : current);
            return false;
        }
        Category category = groupExpenseCategory();
        String description = description(expense.groupName(), expense.description());
        Map<Long, BigDecimal> shares = positiveShares(expense.shares());
        Map<Long, Transaction> byUser = new HashMap<>();
        rows.forEach(row -> byUser.put(row.getUserId(), row));

        Map<Long, Set<LocalDate>> affected = new TreeMap<>();
        Set<Long> users = new TreeSet<>(shares.keySet());
        users.addAll(byUser.keySet());
        Instant now = clock.instant();
        for (Long userId : users) {
            Transaction row = byUser.get(userId);
            BigDecimal share = shares.get(userId);
            Set<LocalDate> dates = affected.computeIfAbsent(userId, id -> new LinkedHashSet<>());
            if (row != null && !row.isDeleted()) {
                dates.add(row.getTransactionDate());
            }
            if (share == null) {
                row.removeGroupShare(expense.version(), now);
            } else if (row == null) {
                transactionRepository.save(Transaction.createForGroupShare(userId, expense.expenseId(),
                        expense.version(), category, share, expense.expenseDate(), description));
                dates.add(expense.expenseDate());
            } else {
                row.syncGroupShare(expense.version(), category, share, expense.expenseDate(), description);
                dates.add(expense.expenseDate());
            }
        }
        // Eşik kontrolü bakiyeyi SQL ile toplar: yeni/değişen satırlar önce veritabanına yazılmalı
        transactionRepository.flush();
        afterChange(affected);
        log.info("Grup harcaması yansıtıldı: expenseId={} sürüm={} kullanıcılar={}", expense.expenseId(),
                expense.version(), shares.keySet());
        return true;
    }

    /** Harcama silindi: tüm yansıyan satırlar silinir. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void remove(Long expenseId) {
        List<Transaction> rows = transactionRepository.findGroupMirrorsForUpdate(expenseId);
        Map<Long, Set<LocalDate>> affected = new TreeMap<>();
        Instant now = clock.instant();
        for (Transaction row : rows) {
            if (!row.isDeleted()) {
                affected.computeIfAbsent(row.getUserId(), id -> new LinkedHashSet<>()).add(row.getTransactionDate());
            }
            row.removeGroupShare(DELETED_VERSION, now);
        }
        transactionRepository.flush();
        afterChange(affected);
        log.info("Grup harcamasının yansımaları silindi: expenseId={} kullanıcılar={}", expenseId, affected.keySet());
    }

    private void afterChange(Map<Long, Set<LocalDate>> affected) {
        // TreeMap: kullanıcılar sabit sırada → bütçe satırları hep aynı sırada kilitlenir (kilitlenme olmaz)
        affected.forEach((userId, dates) -> {
            userCaches.evict(userId);
            if (!dates.isEmpty()) {
                budgetThresholdChecker.check(userId, dates);
            }
        });
    }

    private Category groupExpenseCategory() {
        return categoryRepository.findSystemByCode(SystemCategoryCodes.GROUP_EXPENSE)
                .orElseThrow(() -> new IllegalStateException("Grup Harcaması sistem kategorisi bulunamadı"));
    }

    private static long currentVersion(List<Transaction> rows) {
        return rows.stream().map(Transaction::getSourceVersion)
                .mapToLong(version -> version == null ? -1 : version).max().orElse(-1);
    }

    /** Payı 0 olan katılımcının gideri olmaz (transactions.amount > 0); aynı kişi iki kez gelirse toplanır. */
    private static Map<Long, BigDecimal> positiveShares(List<Share> shares) {
        Map<Long, BigDecimal> result = new HashMap<>();
        if (shares != null) {
            for (Share share : shares) {
                if (share.userId() != null && share.amount() != null && share.amount().signum() > 0) {
                    result.merge(share.userId(), share.amount(), BigDecimal::add);
                }
            }
        }
        return result;
    }

    /** "Ev arkadaşları: Market" — kişisel listede hangi gruptan geldiği görünsün. */
    static String description(String groupName, String description) {
        String text = groupName == null || groupName.isBlank() ? description
                : description == null || description.isBlank() ? groupName : groupName + ": " + description;
        if (text == null) {
            return null;
        }
        return text.length() <= DESCRIPTION_MAX ? text : text.substring(0, DESCRIPTION_MAX - 1) + "…";
    }
}
