package io.github.mtaneja29.ecrp.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.mtaneja29.ecrp.dao.ActionHistoryRepository;
import io.github.mtaneja29.ecrp.dao.BandTotals;
import io.github.mtaneja29.ecrp.dao.CustomerRepository;
import io.github.mtaneja29.ecrp.dao.PredictionResultRepository;
import io.github.mtaneja29.ecrp.dto.BandCount;
import io.github.mtaneja29.ecrp.dto.BandFilter;
import io.github.mtaneja29.ecrp.dto.ChartStep;
import io.github.mtaneja29.ecrp.dto.CustomerDetails;
import io.github.mtaneja29.ecrp.dto.CustomerReview;
import io.github.mtaneja29.ecrp.dto.DashboardCounts;
import io.github.mtaneja29.ecrp.dto.DashboardView;
import io.github.mtaneja29.ecrp.dto.HistoryEntry;
import io.github.mtaneja29.ecrp.dto.PredictionDetails;
import io.github.mtaneja29.ecrp.dto.RiskRow;
import io.github.mtaneja29.ecrp.entity.ActionHistory;
import io.github.mtaneja29.ecrp.entity.ActionStatus;
import io.github.mtaneja29.ecrp.entity.Customer;
import io.github.mtaneja29.ecrp.entity.PredictionResult;
import io.github.mtaneja29.ecrp.entity.RiskBand;

@Service
public class DashboardServiceImpl implements DashboardService {

    private static final Logger log = LoggerFactory.getLogger(DashboardServiceImpl.class);

    private static final int PAGE_SIZE = 20;

    // the database skips page * PAGE_SIZE rows, and that number has to fit in an int
    private static final int MAX_PAGE = Integer.MAX_VALUE / PAGE_SIZE;

    private static final BandCount EMPTY_BAND = new BandCount(0, 0, new BigDecimal("0.00"));

    private final CustomerRepository customerRepository;
    private final PredictionResultRepository predictionResultRepository;
    private final ActionHistoryRepository actionHistoryRepository;
    private final DataLock dataLock;

    @Autowired
    public DashboardServiceImpl(CustomerRepository theCustomerRepository,
                                PredictionResultRepository thePredictionResultRepository,
                                ActionHistoryRepository theActionHistoryRepository,
                                DataLock theDataLock) {
        customerRepository = theCustomerRepository;
        predictionResultRepository = thePredictionResultRepository;
        actionHistoryRepository = theActionHistoryRepository;
        dataLock = theDataLock;
    }

    // one read-only transaction, so an upload finishing half-way through can't mix old and new data
    @Override
    @Transactional(readOnly = true)
    public DashboardView getDashboard(BandFilter band, String search, int page) {
        DashboardCounts counts = countCustomers();
        Page<PredictionResult> resultPage = findNearestPage(band, search.strip(), page);
        return new DashboardView(counts, band,
                resultPage.getNumber(), resultPage.getTotalPages(), resultPage.getTotalElements(),
                toRows(resultPage.getContent()));
    }

    @Override
    public List<ChartStep> getChart() {
        return predictionResultRepository.addUpPercents();
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerReview getReview(Long customerId) {
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new CustomerNotFoundException("No customer with id " + customerId));
        PredictionResult prediction = predictionResultRepository.findByCustomerId(customerId)
                .orElseThrow(() -> new CustomerNotFoundException(
                        "Customer " + customerId + " has not been scored yet"));

        List<HistoryEntry> history = actionHistoryRepository.findByCustomerIdOrderByIdDesc(customerId).stream()
                .map(HistoryEntry::from)
                .toList();

        return new CustomerReview(CustomerDetails.from(customer), PredictionDetails.from(prediction),
                toReasons(prediction.getReasons()), history);
    }

    // an upload locks the old rows until it is done; after 5 seconds say "busy" instead of hanging
    @Override
    @Transactional(timeout = 5)
    public void unflag(Long customerId) {
        changeStatus(customerId, ActionStatus.PENDING, ActionStatus.UNFLAGGED);
    }

    @Override
    @Transactional(timeout = 5)
    public void undoUnflag(Long customerId) {
        changeStatus(customerId, ActionStatus.UNFLAGGED, ActionStatus.PENDING);
    }

    private void changeStatus(Long customerId, ActionStatus oldStatus, ActionStatus newStatus) {
        try {
            if (predictionResultRepository.changeStatus(customerId, oldStatus, newStatus) == 1) {
                actionHistoryRepository.save(new ActionHistory(
                        customerId, newStatus, CurrentUser.name(), Instant.now()));
                log.info("Customer {} set to {} by {}", customerId, newStatus, CurrentUser.name());
            }
            // nothing changed: fine if the customer already has the new status, but they may also be gone,
            // e.g. the page was opened before a new upload replaced the customers
            else if (!predictionResultRepository.existsByCustomerId(customerId)) {
                throw new CustomerNotFoundException(
                        "Customer " + customerId + " no longer exists or has not been scored yet");
            }
        }
        // the second one: this and an upload or clear wait for each other (a deadlock), so MySQL cancels one of them
        catch (QueryTimeoutException | PessimisticLockingFailureException exc) {
            throw new DataBusyException();
        }
    }

    @Override
    public void clearAll() {
        dataLock.acquire();
        try {
            // predictions and history go too (ON DELETE CASCADE)
            customerRepository.deleteAllInBatch();
            log.info("All customers and predictions cleared by {}", CurrentUser.name());
        }
        // an unflag or its undo at the very same moment can make MySQL cancel this one, see changeStatus()
        catch (PessimisticLockingFailureException exc) {
            throw new DataBusyException();
        }
        finally {
            dataLock.release();
        }
    }

    private DashboardCounts countCustomers() {
        List<BandTotals> totals = predictionResultRepository.addUpBands();
        BandCount high = findBand(totals, RiskBand.HIGH);
        BandCount medium = findBand(totals, RiskBand.MEDIUM);
        BandCount low = findBand(totals, RiskBand.LOW);
        BandCount all = new BandCount(
                high.total() + medium.total() + low.total(),
                high.pending() + medium.pending() + low.pending(),
                high.revenueAtRisk().add(medium.revenueAtRisk()).add(low.revenueAtRisk()));
        return new DashboardCounts(customerRepository.count(), all, high, medium, low);
    }

    private BandCount findBand(List<BandTotals> totals, RiskBand band) {
        return totals.stream()
                .filter(row -> row.getRiskBand() == band)
                .map(row -> new BandCount(row.getTotal(), row.getPending(), row.getRevenueAtRisk()))
                .findFirst()
                .orElse(EMPTY_BAND);
    }

    private Page<PredictionResult> findNearestPage(BandFilter band, String search, int page) {
        Page<PredictionResult> resultPage = findPage(band, search, Math.clamp(page, 0, MAX_PAGE));
        // past-the-end page (e.g. after data shrank): fall back to the last real page
        if (resultPage.isEmpty() && resultPage.getTotalPages() > 0) {
            return findPage(band, search, resultPage.getTotalPages() - 1);
        }
        return resultPage;
    }

    private Page<PredictionResult> findPage(BandFilter band, String search, int page) {
        // the id decides between equal risks; without it a customer could show up on two pages
        Pageable pageable = PageRequest.of(page, PAGE_SIZE, Sort.by("churnProbability", "id").descending());
        if (!search.isEmpty()) {
            List<RiskBand> bands = band == BandFilter.ALL
                    ? List.of(RiskBand.values())
                    : List.of(RiskBand.valueOf(band.name()));
            return predictionResultRepository.search(bands, search, pageable);
        }
        return switch (band) {
            case HIGH -> predictionResultRepository.findByRiskBand(RiskBand.HIGH, pageable);
            case MEDIUM -> predictionResultRepository.findByRiskBand(RiskBand.MEDIUM, pageable);
            case LOW -> predictionResultRepository.findByRiskBand(RiskBand.LOW, pageable);
            case ALL -> predictionResultRepository.findAll(pageable);
        };
    }

    // loads the customers of the visible page only, never the whole table
    private List<RiskRow> toRows(List<PredictionResult> predictions) {
        List<Long> customerIds = predictions.stream()
                .map(PredictionResult::getCustomerId)
                .toList();
        Map<Long, Customer> customersById = customerRepository.findAllById(customerIds).stream()
                .collect(Collectors.toMap(Customer::getId, Function.identity()));

        return predictions.stream()
                .map(prediction -> RiskRow.from(customersById.get(prediction.getCustomerId()), prediction))
                .toList();
    }

    // the ML service gave these with the score, one per line; null and empty need a line of our own
    private List<String> toReasons(String saved) {
        if (saved == null) {
            return List.of("This score was saved without reasons. Re-run predictions to see them.");
        }
        if (saved.isEmpty()) {
            return List.of("Nothing stands out: no single factor raises this customer's risk much above average.");
        }
        return saved.lines().toList();
    }
}
