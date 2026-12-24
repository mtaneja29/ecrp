package io.github.mtaneja29.ecrp.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.mtaneja29.ecrp.dao.CustomerRepository;
import io.github.mtaneja29.ecrp.dao.PredictionResultRepository;
import io.github.mtaneja29.ecrp.dto.BandCount;
import io.github.mtaneja29.ecrp.dto.BandFilter;
import io.github.mtaneja29.ecrp.dto.CustomerDetails;
import io.github.mtaneja29.ecrp.dto.CustomerReview;
import io.github.mtaneja29.ecrp.dto.DashboardCounts;
import io.github.mtaneja29.ecrp.dto.DashboardView;
import io.github.mtaneja29.ecrp.dto.PredictionDetails;
import io.github.mtaneja29.ecrp.dto.RiskRow;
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

    private final CustomerRepository customerRepository;
    private final PredictionResultRepository predictionResultRepository;
    private final DataLock dataLock;

    @Autowired
    public DashboardServiceImpl(CustomerRepository theCustomerRepository,
                                PredictionResultRepository thePredictionResultRepository,
                                DataLock theDataLock) {
        customerRepository = theCustomerRepository;
        predictionResultRepository = thePredictionResultRepository;
        dataLock = theDataLock;
    }

    // one read-only transaction, so an upload finishing half-way through can't mix old and new data
    @Override
    @Transactional(readOnly = true)
    public DashboardView getDashboard(BandFilter band, int page) {
        DashboardCounts counts = countCustomers();
        Page<PredictionResult> resultPage = findNearestPage(band, page);
        return new DashboardView(counts, band,
                resultPage.getNumber(), resultPage.getTotalPages(), toRows(resultPage.getContent()));
    }

    @Override
    public CustomerReview getReview(Long customerId) {
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new CustomerNotFoundException("No customer with id " + customerId));
        PredictionResult prediction = predictionResultRepository.findByCustomerId(customerId)
                .orElseThrow(() -> new CustomerNotFoundException(
                        "Customer " + customerId + " has not been scored yet"));

        return new CustomerReview(
                CustomerDetails.from(customer), PredictionDetails.from(prediction), reasonsFor(customer));
    }

    // an upload locks the old rows until it is done; after 5 seconds say "busy" instead of hanging
    @Override
    @Transactional(timeout = 5)
    public void unflag(Long customerId) {
        int updated;
        try {
            updated = predictionResultRepository.markUnflagged(customerId);
        }
        catch (QueryTimeoutException exc) {
            throw new DataBusyException();
        }
        // 0 rows: e.g. the page was opened before a new upload replaced the customers
        if (updated == 0) {
            throw new CustomerNotFoundException(
                    "Customer " + customerId + " no longer exists or has not been scored yet");
        }
        log.info("Customer {} unflagged by {}", customerId, CurrentUser.name());
    }

    @Override
    public void clearAll() {
        dataLock.acquire();
        try {
            // predictions go too (ON DELETE CASCADE)
            customerRepository.deleteAllInBatch();
            log.info("All customers and predictions cleared by {}", CurrentUser.name());
        }
        finally {
            dataLock.release();
        }
    }

    private DashboardCounts countCustomers() {
        BandCount high = countBand(RiskBand.HIGH);
        BandCount medium = countBand(RiskBand.MEDIUM);
        BandCount low = countBand(RiskBand.LOW);
        BandCount all = new BandCount(
                high.total() + medium.total() + low.total(),
                high.pending() + medium.pending() + low.pending());
        return new DashboardCounts(customerRepository.count(), all, high, medium, low);
    }

    private BandCount countBand(RiskBand band) {
        return new BandCount(
                predictionResultRepository.countByRiskBand(band),
                predictionResultRepository.countByRiskBandAndActionStatus(band, ActionStatus.PENDING));
    }

    private Page<PredictionResult> findNearestPage(BandFilter band, int page) {
        Page<PredictionResult> resultPage = findPage(band, Math.clamp(page, 0, MAX_PAGE));
        // past-the-end page (e.g. after data shrank): fall back to the last real page
        if (resultPage.isEmpty() && resultPage.getTotalPages() > 0) {
            return findPage(band, resultPage.getTotalPages() - 1);
        }
        return resultPage;
    }

    private Page<PredictionResult> findPage(BandFilter band, int page) {
        Pageable pageable = PageRequest.of(page, PAGE_SIZE, Sort.by("churnProbability").descending());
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

    // each rule names an attribute that churns noticeably more often in the training data
    private List<String> reasonsFor(Customer customer) {
        List<String> reasons = new ArrayList<>();
        if ("Month-to-month".equals(customer.getContract())) {
            reasons.add("Month-to-month contract - no commitment; the contract type with the highest churn rate");
        }
        if (customer.getTenure() != null && customer.getTenure() <= 12) {
            reasons.add("New customer (" + customer.getTenure() + " months)"
                    + " - churn risk is highest early in the relationship");
        }
        if ("Fiber optic".equals(customer.getInternetService())) {
            reasons.add("Fiber optic internet - historically the highest-churn service tier in this data");
        }
        if ("Electronic check".equals(customer.getPaymentMethod())) {
            reasons.add("Pays by electronic check - the payment method with the highest churn rate");
        }
        if (customer.getMonthlyCharges() != null && customer.getMonthlyCharges() >= 70) {
            reasons.add(String.format(
                    "High monthly charges (%.2f) - customers paying 70+ a month churn about twice as often",
                    customer.getMonthlyCharges()));
        }
        if ("No".equals(customer.getTechSupport())) {
            reasons.add("No tech support add-on - support subscribers churn less");
        }
        if ("No".equals(customer.getOnlineSecurity())) {
            reasons.add("No online security add-on - another retention-correlated service missing");
        }
        if (reasons.isEmpty()) {
            reasons.add("No single high-risk attribute stands out; the score comes from the combination of factors.");
        }
        return reasons;
    }
}
