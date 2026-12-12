package com.cuzdan.group.service;

import static com.cuzdan.group.exception.GroupErrorCode.FILTER_INVALID_AMOUNT_RANGE;
import static com.cuzdan.group.exception.GroupErrorCode.FILTER_INVALID_DATE_RANGE;
import static com.cuzdan.group.exception.GroupErrorCode.GROUP_EXPENSE_NOT_FOUND;
import static com.cuzdan.group.exception.GroupErrorCode.GROUP_EXPENSE_USER_NOT_MEMBER;
import static com.cuzdan.group.exception.GroupErrorCode.SPLIT_FIELDS_MISMATCH;

import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.BusinessException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import com.cuzdan.common.web.PageResponse;
import com.cuzdan.group.dto.request.GroupExpenseFilter;
import com.cuzdan.group.dto.request.GroupExpenseRequest;
import com.cuzdan.group.dto.request.GroupExpenseRequest.ShareRequest;
import com.cuzdan.group.dto.response.GroupExpenseResponse;
import com.cuzdan.group.dto.response.GroupExpenseSummaryResponse;
import com.cuzdan.group.entity.ExpenseCategory;
import com.cuzdan.group.entity.ExpenseGroup;
import com.cuzdan.group.entity.ExpenseShare;
import com.cuzdan.group.entity.GroupExpense;
import com.cuzdan.group.entity.GroupExpense.ShareValues;
import com.cuzdan.group.entity.GroupMember;
import com.cuzdan.group.entity.SplitType;
import com.cuzdan.group.event.ExpenseShareItem;
import com.cuzdan.group.event.GroupExpenseCreatedEvent;
import com.cuzdan.group.event.GroupExpenseDeletedEvent;
import com.cuzdan.group.event.GroupExpenseUpdatedEvent;
import com.cuzdan.group.repository.GroupExpenseRepository;
import com.cuzdan.group.repository.GroupExpenseRepository.ShareRow;
import com.cuzdan.group.repository.GroupExpenseSpecifications;
import com.cuzdan.group.repository.GroupMemberRepository;
import com.cuzdan.group.service.SplitCalculator.Portion;
import com.cuzdan.group.service.SplitCalculator.Share;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Grup harcamaları (plan §8.3): filtreli sayfalı liste, detay, ekleme, düzenleme, silme.
 * <ul>
 *   <li>Okuma: aktif üye (arşivli grupta da).</li>
 *   <li>Ekleme: aktif üye, grup ACTIVE. Ödeyen herhangi bir aktif üye olabilir (plan §10).</li>
 *   <li>Düzenleme / silme: ekleyen ya da OWNER (GroupAccessService.requireExpenseEditor).</li>
 * </ul>
 * Her yazma grubun satırını kilitler (GroupAccessService.lockForWrite): arşivleme / ayrılmanın "bakiye 0" kontrolü
 * ile eşzamanlı harcama birbirinin arasına giremez. Olaylar commit sonrası yayınlanır (GroupEventLogger, Faz 6'da
 * RabbitMQ).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GroupExpenseService {

    private final GroupExpenseRepository expenseRepository;
    private final GroupMemberRepository memberRepository;
    private final GroupAccessService access;
    private final BalanceQuery balanceQuery;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    // ---------- okuma ----------

    /**
     * Filtreli, sayfalı liste. Sayfanın boyutundan bağımsız 4 sorgu: sayfa, toplam sayı (COUNT), sayfanın payları,
     * grubun üye adları.
     */
    @Transactional(readOnly = true)
    public PageResponse<GroupExpenseSummaryResponse> list(Long groupId, Long userId, GroupExpenseFilter filter,
                                                          Pageable pageable) {
        GroupMember me = access.requireMember(groupId, userId);
        validateRanges(filter);
        Page<GroupExpense> page = expenseRepository.findAll(toSpecification(groupId, filter),
                SortWhitelist.EXPENSES.sanitize(pageable));

        List<Long> ids = page.getContent().stream().map(GroupExpense::getId).toList();
        Map<Long, List<ShareRow>> sharesByExpense = ids.isEmpty() ? Map.of()
                : expenseRepository.findShareRows(ids).stream().collect(Collectors.groupingBy(ShareRow::getExpenseId));
        Map<Long, String> names = names(memberRepository.findByGroupId(groupId));

        return PageResponse.of(page, expense -> {
            List<ShareRow> shares = sharesByExpense.getOrDefault(expense.getId(), List.of());
            var myShare = shares.stream().filter(s -> s.getUserId().equals(userId))
                    .map(ShareRow::getAmount).findFirst().orElse(null);
            return new GroupExpenseSummaryResponse(expense.getId(), expense.getDescription(), expense.getAmount(),
                    expense.getCurrency(), expense.getCategory(), expense.getExpenseDate(), expense.getSplitType(),
                    expense.getPaidByUserId(), names.get(expense.getPaidByUserId()), shares.size(), myShare,
                    canEdit(me, expense), expense.getCreatedAt());
        });
    }

    @Transactional(readOnly = true)
    public GroupExpenseResponse detail(Long groupId, Long expenseId, Long userId) {
        GroupMember me = access.requireMember(groupId, userId);
        GroupExpense expense = expenseRepository.findByIdAndGroupIdAndDeletedAtIsNull(expenseId, groupId)
                .orElseThrow(() -> new ResourceNotFoundException(GROUP_EXPENSE_NOT_FOUND));
        return toResponse(expense, me, names(memberRepository.findByGroupId(groupId)));
    }

    // ---------- yazma ----------

    @Transactional
    public GroupExpenseResponse create(Long groupId, Long userId, GroupExpenseRequest request) {
        GroupMember me = access.requireActiveGroupMember(groupId, userId);
        ExpenseGroup group = me.getGroup();
        access.lockForWrite(group);
        List<GroupMember> members = memberRepository.findByGroupId(groupId);
        List<Share> shares = calculate(request, activeIds(members));

        GroupExpense expense = new GroupExpense(group, request.paidByUserId(), request.amount(),
                request.description().trim(), categoryOf(request), request.expenseDate(), request.splitType(), userId);
        shares.forEach(s -> expense.addShare(s.userId(), s.amount(), s.percent()));
        expenseRepository.save(expense);
        balanceQuery.evict(groupId); // commit sonrası uygulanır

        events.publishEvent(new GroupExpenseCreatedEvent(expense.getId(), groupId, group.getName(), userId,
                me.getDisplayName(), expense.getPaidByUserId(), expense.getAmount(), expense.getCurrency(),
                expense.getDescription(), expense.getCategory(), expense.getExpenseDate(), shareItems(shares)));
        log.info("Grup harcaması eklendi: groupId={}, expenseId={}, amount={}, splitType={}", groupId,
                expense.getId(), expense.getAmount(), expense.getSplitType());
        return toResponse(expense, me, names(members));
    }

    /**
     * Düzenleme: tutar, ödeyen, tip ve paylar değişebilir; paylar yeniden hesaplanıp yerinde eşitlenir.
     * Eşzamanlı iki düzenlemede @Version ikincisini 409 CONCURRENT_MODIFICATION ile reddeder.
     */
    @Transactional
    public GroupExpenseResponse update(Long groupId, Long expenseId, Long userId, GroupExpenseRequest request) {
        GroupExpense expense = access.requireExpenseEditor(groupId, expenseId, userId);
        GroupMember me = access.requireMember(groupId, userId);
        ExpenseGroup group = me.getGroup();
        access.lockForWrite(group);
        List<GroupMember> members = memberRepository.findByGroupId(groupId);
        List<Share> shares = calculate(request, activeIds(members));

        expense.update(request.paidByUserId(), request.amount(), request.description().trim(), categoryOf(request),
                request.expenseDate(), request.splitType());
        Map<Long, ShareValues> values = new LinkedHashMap<>();
        shares.forEach(s -> values.put(s.userId(), new ShareValues(s.amount(), s.percent())));
        expense.replaceShares(values);
        balanceQuery.evict(groupId);
        // Olaydaki version commit'te yazılacak değer olsun: flush UPDATE'i çalıştırır ve @Version'ı artırır
        expenseRepository.flush();

        events.publishEvent(new GroupExpenseUpdatedEvent(expense.getId(), expense.getVersion(), groupId,
                group.getName(), userId, me.getDisplayName(), expense.getPaidByUserId(), expense.getAmount(),
                expense.getCurrency(), expense.getDescription(), expense.getCategory(), expense.getExpenseDate(),
                shareItems(shares)));
        log.info("Grup harcaması güncellendi: groupId={}, expenseId={}, amount={}", groupId, expenseId,
                expense.getAmount());
        return toResponse(expense, me, names(members));
    }

    /** Soft delete: harcama bakiyeden ve listelerden düşer; satır ve paylar denetim için kalır. */
    @Transactional
    public void delete(Long groupId, Long expenseId, Long userId) {
        GroupExpense expense = access.requireExpenseEditor(groupId, expenseId, userId);
        GroupMember me = access.requireMember(groupId, userId);
        access.lockForWrite(me.getGroup());
        List<Long> participants = expense.getShares().stream().map(ExpenseShare::getUserId).toList();
        expense.softDelete(clock.instant());
        balanceQuery.evict(groupId);

        events.publishEvent(new GroupExpenseDeletedEvent(expenseId, groupId, me.getGroup().getName(), userId,
                me.getDisplayName(), expense.getDescription(), expense.getAmount(), participants));
        log.info("Grup harcaması silindi: groupId={}, expenseId={}", groupId, expenseId);
    }

    // ---------- bölüştürme ----------

    /**
     * İstekteki alanları bölüştürme tipine göre okur, kişilerin aktif üye olduğunu doğrular ve payları
     * SplitCalculator'a hesaplatır (toplam = tutar garantisi oradadır).
     */
    private static List<Share> calculate(GroupExpenseRequest request, Set<Long> activeMembers) {
        SplitType type = request.splitType();
        boolean hasParticipants = request.participantIds() != null && !request.participantIds().isEmpty();
        boolean hasShares = request.shares() != null && !request.shares().isEmpty();

        requireMember(request.paidByUserId(), activeMembers);
        if (type == SplitType.EQUAL) {
            if (!hasParticipants || hasShares) {
                throw new BusinessException(SPLIT_FIELDS_MISMATCH, type, "yalnızca participantIds");
            }
            request.participantIds().forEach(id -> requireMember(id, activeMembers));
            return SplitCalculator.equal(request.amount(), request.participantIds(), request.paidByUserId());
        }

        boolean exact = type == SplitType.EXACT;
        Function<ShareRequest, Object> expected = exact ? ShareRequest::amount : ShareRequest::percent;
        Function<ShareRequest, Object> other = exact ? ShareRequest::percent : ShareRequest::amount;
        String field = exact ? "yalnızca shares[].amount" : "yalnızca shares[].percent";
        if (!hasShares || hasParticipants
                || request.shares().stream().anyMatch(s -> expected.apply(s) == null || other.apply(s) != null)) {
            throw new BusinessException(SPLIT_FIELDS_MISMATCH, type, field);
        }
        request.shares().forEach(s -> requireMember(s.userId(), activeMembers));
        List<Portion> portions = request.shares().stream()
                .map(s -> new Portion(s.userId(), exact ? s.amount() : s.percent()))
                .toList();
        return exact
                ? SplitCalculator.exact(request.amount(), portions)
                : SplitCalculator.percentage(request.amount(), portions, request.paidByUserId());
    }

    private static void requireMember(Long userId, Set<Long> activeMembers) {
        if (userId != null && !activeMembers.contains(userId)) {
            throw new BusinessException(GROUP_EXPENSE_USER_NOT_MEMBER, userId);
        }
    }

    private static ExpenseCategory categoryOf(GroupExpenseRequest request) {
        return request.category() != null ? request.category() : ExpenseCategory.OTHER;
    }

    private static List<ExpenseShareItem> shareItems(List<Share> shares) {
        return shares.stream().map(s -> new ExpenseShareItem(s.userId(), s.amount())).toList();
    }

    // ---------- filtre ----------

    private static void validateRanges(GroupExpenseFilter filter) {
        LocalDate start = filter.startDate();
        LocalDate end = filter.endDate();
        if (start != null && end != null && start.isAfter(end)) {
            throw new BaseException(FILTER_INVALID_DATE_RANGE);
        }
        if (filter.minAmount() != null && filter.maxAmount() != null
                && filter.minAmount().compareTo(filter.maxAmount()) > 0) {
            throw new BaseException(FILTER_INVALID_AMOUNT_RANGE);
        }
    }

    /** Grup ve "silinmemiş" her zaman; diğerleri yalnızca doluysa. */
    private static Specification<GroupExpense> toSpecification(Long groupId, GroupExpenseFilter filter) {
        List<Specification<GroupExpense>> specs = new ArrayList<>();
        specs.add(GroupExpenseSpecifications.activeInGroup(groupId));
        if (filter.paidBy() != null) {
            specs.add(GroupExpenseSpecifications.paidBy(filter.paidBy()));
        }
        if (filter.participantId() != null) {
            specs.add(GroupExpenseSpecifications.hasParticipant(filter.participantId()));
        }
        if (filter.category() != null) {
            specs.add(GroupExpenseSpecifications.hasCategory(filter.category()));
        }
        if (filter.startDate() != null) {
            specs.add(GroupExpenseSpecifications.dateFrom(filter.startDate()));
        }
        if (filter.endDate() != null) {
            specs.add(GroupExpenseSpecifications.dateTo(filter.endDate()));
        }
        if (filter.minAmount() != null) {
            specs.add(GroupExpenseSpecifications.amountMin(filter.minAmount()));
        }
        if (filter.maxAmount() != null) {
            specs.add(GroupExpenseSpecifications.amountMax(filter.maxAmount()));
        }
        if (StringUtils.hasText(filter.q())) {
            specs.add(GroupExpenseSpecifications.descriptionContains(filter.q()));
        }
        return Specification.allOf(specs);
    }

    // ---------- yanıt ----------

    /** Ekleyen ya da OWNER, ve grup aktif (arşivli grupta hiçbir harcama düzenlenemez). */
    private static boolean canEdit(GroupMember me, GroupExpense expense) {
        return me.getGroup().isActive() && (me.isOwner() || expense.getCreatedBy().equals(me.getUserId()));
    }

    /**
     * Paylar kullanıcı kimliğine göre sıralanır. Entity'deki {@code @OrderBy} yalnızca listeyi veritabanından
     * yüklerken çalışır; yeni eklenen ya da güncellenen harcamanın listesi bellekteki ekleme sırasındadır. Burada
     * sıralamak POST, PUT ve GET yanıtlarının aynı sırada gelmesini sağlar.
     */
    private GroupExpenseResponse toResponse(GroupExpense expense, GroupMember me, Map<Long, String> names) {
        List<GroupExpenseResponse.Share> shares = expense.getShares().stream()
                .sorted(Comparator.comparing(ExpenseShare::getUserId))
                .map(s -> new GroupExpenseResponse.Share(s.getUserId(), names.get(s.getUserId()), s.getShareAmount(),
                        s.getSharePercent()))
                .toList();
        return new GroupExpenseResponse(expense.getId(), expense.getDescription(), expense.getAmount(),
                expense.getCurrency(), expense.getCategory(), expense.getExpenseDate(), expense.getSplitType(),
                expense.getPaidByUserId(), names.get(expense.getPaidByUserId()), expense.getCreatedBy(),
                names.get(expense.getCreatedBy()), canEdit(me, expense), expense.getCreatedAt(),
                expense.getUpdatedAt(), shares);
    }

    /** Ayrılmış üyeler dahil tüm adlar: geçmiş harcamada ayrılan kişinin adı da görünür. */
    private static Map<Long, String> names(List<GroupMember> members) {
        return members.stream().collect(Collectors.toMap(GroupMember::getUserId, GroupMember::getDisplayName));
    }

    /** Yalnızca aktif üyeler: yeni pay ve ödeyen yalnızca onlardan olabilir. */
    private static Set<Long> activeIds(List<GroupMember> members) {
        return members.stream().filter(GroupMember::isActive).map(GroupMember::getUserId).collect(Collectors.toSet());
    }
}
