package com.cuzdan.budget.service;

import com.cuzdan.budget.config.TimeConfig;
import com.cuzdan.budget.dto.request.BillFilter;
import com.cuzdan.budget.dto.request.BillPayRequest;
import com.cuzdan.budget.dto.request.BillRequest;
import com.cuzdan.budget.dto.response.BillPayResponse;
import com.cuzdan.budget.dto.response.BillResponse;
import com.cuzdan.budget.entity.Bill;
import com.cuzdan.budget.entity.BillRecurrence;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.Transaction;
import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.budget.mapper.BillMapper;
import com.cuzdan.budget.repository.BillRepository;
import com.cuzdan.budget.repository.TransactionRepository;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import com.cuzdan.common.web.PageResponse;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Vadeli faturalar (plan §8.2).
 * <ul>
 *   <li>Sahiplik: başkasının faturası → 404</li>
 *   <li>Kategori: {@link ExpenseCategories} (görünür, GİDER tipinde, aktif; değişmiyorsa pasif olabilir)</li>
 *   <li>Durum: ödenmemiş fatura PENDING/OVERDUE (son ödeme tarihinden türetilir); PAID son durum (409)</li>
 *   <li>Ödeme: tek transaction'da gider kaydı (source = BILL) + fatura PAID + MONTHLY ise sonraki ay.
 *       Çift gönderimde ikinci istek ya PAID görür (409) ya da @Version çakışması alır (409); ikisinde de
 *       ikinci gider kaydı commit edilmez.</li>
 *   <li>Ödeme bir gider olduğu için bütçe eşiği kontrol edilir ({@link BudgetThresholdChecker})</li>
 * </ul>
 * Silme her durumda fizikseldir; ödemeyle oluşmuş gider kaydı kalır.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BillService {

    static final SortWhitelist SORTS = new SortWhitelist(Set.of("dueDate", "amount", "paidDate", "createdAt"),
            Sort.by(Sort.Order.asc("dueDate")), Sort.Order.asc("id"));

    private final BillRepository billRepository;
    private final TransactionRepository transactionRepository;
    private final ExpenseCategories expenseCategories;
    private final BillMapper billMapper;
    private final BudgetThresholdChecker budgetThresholdChecker;
    private final Clock clock;
    private final UserCacheEvictor userCaches;

    @Transactional(readOnly = true)
    public PageResponse<BillResponse> list(Long userId, BillFilter filter, Pageable pageable) {
        validateRange(filter);
        return PageResponse.of(billRepository.search(userId, filter.status(), filter.startDate(), filter.endDate(),
                SORTS.sanitize(pageable)), billMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public BillResponse get(Long userId, Long id) {
        return billMapper.toResponse(findOwned(userId, id));
    }

    @Transactional
    public BillResponse create(Long userId, BillRequest request) {
        userCaches.evict(userId);
        Category category = expenseCategories.resolve(userId, request.categoryId(), null,
                BudgetErrorCode.BILL_CATEGORY_NOT_EXPENSE);
        Bill bill = billRepository.save(Bill.create(userId, category, request.name(), request.amount(),
                request.dueDate(), request.recurrenceOrDefault(), today()));
        return billMapper.toResponse(bill);
    }

    @Transactional
    public BillResponse update(Long userId, Long id, BillRequest request) {
        userCaches.evict(userId);
        Bill bill = findUnpaid(userId, id);
        Category category = expenseCategories.resolve(userId, request.categoryId(), bill.getCategory(),
                BudgetErrorCode.BILL_CATEGORY_NOT_EXPENSE);
        bill.update(category, request.name(), request.amount(), request.dueDate(), request.recurrenceOrDefault(),
                today());
        return billMapper.toResponse(bill);
    }

    @Transactional
    public BillPayResponse pay(Long userId, Long id, BillPayRequest request) {
        userCaches.evict(userId);
        Bill bill = findUnpaid(userId, id);
        LocalDate today = today();
        LocalDate paidDate = request.paidDate() != null ? request.paidDate() : today;
        if (paidDate.isAfter(today)) {
            throw new BaseException(BudgetErrorCode.BILL_PAID_DATE_IN_FUTURE);
        }
        BigDecimal paidAmount = request.paidAmount() != null ? request.paidAmount() : bill.getAmount();

        // IDENTITY: save hemen INSERT eder, id faturaya yazılabilir
        Transaction expense = transactionRepository.save(Transaction.createForBill(userId, bill.getId(),
                bill.getCategory(), paidAmount, paidDate, bill.getName(), request.paymentMethod()));
        bill.pay(paidAmount, paidDate, expense.getId());

        Bill next = bill.getRecurrence() == BillRecurrence.MONTHLY ? billRepository.save(bill.nextMonth(today)) : null;
        log.info("Fatura ödendi: billId={}, userId={}, transactionId={}, nextBillId={}", id, userId,
                expense.getId(), next != null ? next.getId() : null);
        budgetThresholdChecker.check(userId, paidDate);
        return new BillPayResponse(billMapper.toResponse(bill), expense.getId(),
                next != null ? billMapper.toResponse(next) : null);
    }

    @Transactional
    public void delete(Long userId, Long id) {
        userCaches.evict(userId);
        billRepository.delete(findOwned(userId, id));
    }

    private LocalDate today() {
        return TimeConfig.today(clock);
    }

    private static void validateRange(BillFilter filter) {
        LocalDate start = filter.startDate();
        LocalDate end = filter.endDate();
        if (start != null && end != null) {
            if (start.isAfter(end)) {
                throw new BaseException(BudgetErrorCode.FILTER_INVALID_DATE_RANGE);
            }
            if (end.isAfter(start.plusYears(TransactionService.MAX_RANGE_YEARS))) {
                throw new BaseException(BudgetErrorCode.FILTER_DATE_RANGE_TOO_LONG, TransactionService.MAX_RANGE_YEARS);
            }
        }
    }

    private Bill findOwned(Long userId, Long id) {
        return billRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException(BudgetErrorCode.BILL_NOT_FOUND));
    }

    private Bill findUnpaid(Long userId, Long id) {
        Bill bill = findOwned(userId, id);
        if (bill.isPaid()) {
            throw new ConflictException(BudgetErrorCode.BILL_ALREADY_PAID);
        }
        return bill;
    }
}
