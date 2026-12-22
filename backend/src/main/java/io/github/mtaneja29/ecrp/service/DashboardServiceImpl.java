package io.github.mtaneja29.ecrp.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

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
import io.github.mtaneja29.ecrp.dto.CustomerReview;
import io.github.mtaneja29.ecrp.dto.DashboardView;
import io.github.mtaneja29.ecrp.dto.RiskRow;
import io.github.mtaneja29.ecrp.entity.Customer;
import io.github.mtaneja29.ecrp.entity.PredictionResult;

@Service
public class DashboardServiceImpl implements DashboardService {

    private static final int PAGE_SIZE = 20;
    private static final Set<String> BANDS = Set.of("ALL", "HIGH", "MEDIUM", "LOW");

    private CustomerRepository customerRepository;
    private PredictionResultRepository predictionResultRepository;
    private DataLock dataLock;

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
    public DashboardView getDashboard(String band, int page) {
        if (band == null || !BANDS.contains(band)) {
            band = "HIGH";
        }
        if (page < 0) {
            page = 0;
        }

        long totalCustomers = customerRepository.count();
        long high = predictionResultRepository.countByRiskBand("HIGH");
        long highPending = predictionResultRepository.countByRiskBandAndActionStatus("HIGH", "PENDING");
        long medium = predictionResultRepository.countByRiskBand("MEDIUM");
        long mediumPending = predictionResultRepository.countByRiskBandAndActionStatus("MEDIUM", "PENDING");
        long low = predictionResultRepository.countByRiskBand("LOW");
        long lowPending = predictionResultRepository.countByRiskBandAndActionStatus("LOW", "PENDING");
        long totalPending = highPending + mediumPending + lowPending;
        boolean scored = (high + medium + low) > 0;

        Page<PredictionResult> resultPage = fetchPage(band, page);
        // past-the-end page (e.g. after data shrank): fall back to the last real page
        if (resultPage.isEmpty() && page > 0 && resultPage.getTotalPages() > 0) {
            page = resultPage.getTotalPages() - 1;
            resultPage = fetchPage(band, page);
        }

        // load customers for the visible page only, never the whole table
        List<Long> customerIds = resultPage.getContent().stream()
                .map(PredictionResult::getCustomerId)
                .toList();
        Map<Long, Customer> customersById = customerRepository.findAllById(customerIds).stream()
                .collect(Collectors.toMap(Customer::getId, Function.identity()));

        List<RiskRow> rows = new ArrayList<>();
        for (PredictionResult result : resultPage.getContent()) {
            rows.add(toRow(result, customersById.get(result.getCustomerId())));
        }

        return new DashboardView(totalCustomers, totalPending, high, highPending, medium, mediumPending, low, lowPending, scored, rows,
                band, resultPage.getNumber(), resultPage.getTotalPages());
    }

    private Page<PredictionResult> fetchPage(String band, int page) {
        Pageable pageable = PageRequest.of(page, PAGE_SIZE,
                Sort.by("churnProbability").descending());
        if ("ALL".equals(band)) {
            return predictionResultRepository.findAll(pageable);
        }
        return predictionResultRepository.findByRiskBand(band, pageable);
    }

    @Override
    public CustomerReview getReview(Long customerId) {
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new IllegalArgumentException("No customer with id " + customerId));
        PredictionResult prediction = predictionResultRepository.findByCustomerId(customerId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Customer " + customerId + " has not been scored yet"));

        String percentage = String.format("%.1f%%", prediction.getChurnProbability() * 100);
        return new CustomerReview(customer, prediction, percentage, reasonsFor(customer));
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
            throw new IllegalArgumentException(
                    "Customer " + customerId + " no longer exists or has not been scored yet");
        }
    }

    @Override
    public void clearAll() {
        dataLock.acquire();
        try {
            // predictions go too (ON DELETE CASCADE)
            customerRepository.deleteAllInBatch();
        }
        finally {
            dataLock.release();
        }
    }

    private RiskRow toRow(PredictionResult r, Customer c) {
        return new RiskRow(
                c.getId(),
                c.getExternalId(),
                c.getContract(),
                c.getTenure(),
                c.getMonthlyCharges(),
                String.format("%.1f%%", r.getChurnProbability() * 100),
                r.getRiskBand(),
                r.getActionStatus());
    }

    // each rule names an attribute that churns noticeably more often in the training data
    private List<String> reasonsFor(Customer c) {
        List<String> reasons = new ArrayList<>();
        if ("Month-to-month".equals(c.getContract())) {
            reasons.add("Month-to-month contract - no commitment; the contract type with the highest churn rate");
        }
        if (c.getTenure() != null && c.getTenure() <= 12) {
            reasons.add("New customer (" + c.getTenure() + " months) - churn risk is highest early in the relationship");
        }
        if ("Fiber optic".equals(c.getInternetService())) {
            reasons.add("Fiber optic internet - historically the highest-churn service tier in this data");
        }
        if ("Electronic check".equals(c.getPaymentMethod())) {
            reasons.add("Pays by electronic check - the payment method with the highest churn rate");
        }
        if (c.getMonthlyCharges() != null && c.getMonthlyCharges() >= 70) {
            reasons.add(String.format("High monthly charges (%.2f) - customers paying 70+ a month churn about twice as often",
                    c.getMonthlyCharges()));
        }
        if ("No".equals(c.getTechSupport())) {
            reasons.add("No tech support add-on - support subscribers churn less");
        }
        if ("No".equals(c.getOnlineSecurity())) {
            reasons.add("No online security add-on - another retention-correlated service missing");
        }
        if (reasons.isEmpty()) {
            reasons.add("No single high-risk attribute stands out; the score comes from the combination of factors.");
        }
        return reasons;
    }
}
