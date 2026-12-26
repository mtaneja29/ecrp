package io.github.mtaneja29.ecrp.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import io.github.mtaneja29.ecrp.dao.CustomerRepository;
import io.github.mtaneja29.ecrp.dto.UploadReceipt;
import io.github.mtaneja29.ecrp.entity.Customer;

import jakarta.persistence.EntityManager;

@Service
public class UploadServiceImpl implements UploadService {

    private static final Logger log = LoggerFactory.getLogger(UploadServiceImpl.class);

    private static final List<String> REQUIRED_COLUMNS = List.of(
            "customerID", "gender", "SeniorCitizen", "Partner", "Dependents",
            "tenure", "PhoneService", "MultipleLines", "InternetService",
            "OnlineSecurity", "OnlineBackup", "DeviceProtection", "TechSupport",
            "StreamingTV", "StreamingMovies", "Contract", "PaperlessBilling",
            "PaymentMethod", "MonthlyCharges", "TotalCharges");

    // must mirror the ML service's Pydantic whitelists, or rows that load here fail there
    private static final Set<String> YES_NO = Set.of("Yes", "No");
    private static final Set<String> GENDERS = Set.of("Male", "Female");
    private static final Set<String> PHONE_ADDON = Set.of("Yes", "No", "No phone service");
    private static final Set<String> INTERNET_TYPES = Set.of("DSL", "Fiber optic", "No");
    private static final Set<String> INTERNET_ADDON = Set.of("Yes", "No", "No internet service");
    private static final Set<String> CONTRACTS = Set.of("Month-to-month", "One year", "Two year");
    private static final Set<String> PAYMENT_METHODS = Set.of(
            "Electronic check", "Mailed check",
            "Bank transfer (automatic)", "Credit card (automatic)");

    private static final int MAX_SAMPLE_ERRORS = 5;

    // rows inserted per batch; keep in step with hibernate.jdbc.batch_size
    private static final int BATCH_SIZE = 1000;

    // size of the external_id column
    private static final int MAX_ID_LENGTH = 32;

    private final CustomerRepository customerRepository;
    private final EntityManager entityManager;
    private final TransactionTemplate transactionTemplate;
    private final DataLock dataLock;

    @Autowired
    public UploadServiceImpl(CustomerRepository theCustomerRepository,
                             EntityManager theEntityManager,
                             TransactionTemplate theTransactionTemplate,
                             DataLock theDataLock) {
        customerRepository = theCustomerRepository;
        entityManager = theEntityManager;
        transactionTemplate = theTransactionTemplate;
        dataLock = theDataLock;
    }

    @Override
    public UploadReceipt load(MultipartFile theFile) {
        dataLock.acquire();
        try {
            // TransactionTemplate instead of @Transactional, so the commit happens before the
            // lock is released: a scan can't start until the new data is really there
            UploadReceipt receipt = transactionTemplate.execute(status -> replaceCustomers(theFile));
            // counts only: the sample errors quote the file, which is customer data
            log.info("Upload by {} finished: {} rows received, {} loaded, {} skipped",
                    CurrentUser.name(), receipt.rowsReceived(), receipt.rowsLoaded(), receipt.rowsSkipped());
            return receipt;
        }
        // an unflag or its undo at the very same moment can make MySQL cancel the upload; the old data
        // is still there
        catch (PessimisticLockingFailureException exc) {
            throw new DataBusyException();
        }
        finally {
            dataLock.release();
        }
    }

    // runs in one transaction: if anything throws, MySQL rolls back and the old data is still there
    private UploadReceipt replaceCustomers(MultipartFile theFile) {

        List<String> errors = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        List<Customer> batch = new ArrayList<>(BATCH_SIZE);
        int received = 0;
        int loaded = 0;

        try (Reader reader = openWithoutBom(theFile);
             CSVParser parser = CSVFormat.DEFAULT.builder()
                     .setHeader()
                     .setSkipHeaderRecord(true)
                     .setTrim(true)
                     .build()
                     .parse(reader)) {

            List<String> missing = REQUIRED_COLUMNS.stream()
                    .filter(col -> !parser.getHeaderNames().contains(col))
                    .toList();
            if (!missing.isEmpty()) {
                throw new IllegalArgumentException("CSV is missing required columns: " + missing
                        + ". Is it a comma-separated CSV file?");
            }

            // DELETE, not TRUNCATE: TRUNCATE can't be rolled back, and it restarts ids at 1, so an old
            // page could act on a different customer. Predictions and history go too (ON DELETE CASCADE).
            customerRepository.deleteAllInBatch();

            for (CSVRecord record : parser) {
                received++;
                try {
                    Customer customer = toCustomer(record);
                    if (!seenIds.add(customer.getExternalId())) {
                        throw new IllegalArgumentException("duplicate customerID");
                    }
                    batch.add(customer);
                }
                catch (IllegalArgumentException exc) {
                    if (errors.size() < MAX_SAMPLE_ERRORS) {
                        // a short row may end before the customerID column
                        String id = record.isSet("customerID") ? record.get("customerID") : "?";
                        errors.add("Row " + record.getRecordNumber()
                                + " (id " + id + "): " + exc.getMessage());
                    }
                }

                if (batch.size() == BATCH_SIZE) {
                    loaded += saveBatch(batch);
                }
            }
        }
        catch (IOException | UncheckedIOException exc) {
            // we can't tell where the next row starts, so nothing after this point can be trusted
            throw new IllegalArgumentException("the CSV is broken near row " + (received + 1)
                    + " - check for a quote mark that is never closed", exc);
        }

        // save the final partial batch
        loaded += saveBatch(batch);

        if (loaded == 0) {
            throw new IllegalArgumentException("the file has no valid customer rows. "
                    + (errors.isEmpty() ? "" : errors.get(0)));
        }

        return new UploadReceipt(received, loaded, received - loaded, errors);
    }

    // Excel's "CSV UTF-8" format puts an invisible character (a BOM) before the first column name
    private Reader openWithoutBom(MultipartFile theFile) throws IOException {
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(theFile.getInputStream(), StandardCharsets.UTF_8));
        reader.mark(1);
        if (reader.read() != '\uFEFF') {
            reader.reset();
        }
        return reader;
    }

    private int saveBatch(List<Customer> batch) {
        int size = batch.size();
        customerRepository.saveAll(batch);
        // JPA remembers saved entities until the transaction ends; forget them to keep memory flat
        entityManager.flush();
        entityManager.clear();
        batch.clear();
        return size;
    }

    private Customer toCustomer(CSVRecord record) {
        // e.g. an unquoted 1,234.50 splits into two columns, and the total would be read as 1
        if (!record.isConsistent()) {
            throw new IllegalArgumentException("wrong number of columns");
        }

        Customer customer = new Customer();
        customer.setExternalId(requireText(record.get("customerID"), "customerID"));
        if (customer.getExternalId().length() > MAX_ID_LENGTH) {
            throw new IllegalArgumentException("customerID is longer than " + MAX_ID_LENGTH + " characters");
        }
        customer.setGender(oneOf(record.get("gender"), GENDERS, "gender"));
        customer.setSeniorCitizen(intInRange(record.get("SeniorCitizen"), "SeniorCitizen", 0, 1));
        customer.setPartner(oneOf(record.get("Partner"), YES_NO, "Partner"));
        customer.setDependents(oneOf(record.get("Dependents"), YES_NO, "Dependents"));
        customer.setTenure(intInRange(record.get("tenure"), "tenure", 0, 120));
        customer.setPhoneService(oneOf(record.get("PhoneService"), YES_NO, "PhoneService"));
        customer.setMultipleLines(oneOf(record.get("MultipleLines"), PHONE_ADDON, "MultipleLines"));
        customer.setInternetService(oneOf(record.get("InternetService"), INTERNET_TYPES, "InternetService"));
        customer.setOnlineSecurity(oneOf(record.get("OnlineSecurity"), INTERNET_ADDON, "OnlineSecurity"));
        customer.setOnlineBackup(oneOf(record.get("OnlineBackup"), INTERNET_ADDON, "OnlineBackup"));
        customer.setDeviceProtection(oneOf(record.get("DeviceProtection"), INTERNET_ADDON, "DeviceProtection"));
        customer.setTechSupport(oneOf(record.get("TechSupport"), INTERNET_ADDON, "TechSupport"));
        customer.setStreamingTv(oneOf(record.get("StreamingTV"), INTERNET_ADDON, "StreamingTV"));
        customer.setStreamingMovies(oneOf(record.get("StreamingMovies"), INTERNET_ADDON, "StreamingMovies"));
        customer.setContract(oneOf(record.get("Contract"), CONTRACTS, "Contract"));
        customer.setPaperlessBilling(oneOf(record.get("PaperlessBilling"), YES_NO, "PaperlessBilling"));
        customer.setPaymentMethod(oneOf(record.get("PaymentMethod"), PAYMENT_METHODS, "PaymentMethod"));
        customer.setMonthlyCharges(doubleInRange(record.get("MonthlyCharges"), "MonthlyCharges", 0, 500));

        // a brand-new customer has not been billed yet, so a blank total is normal
        String totalCharges = record.get("TotalCharges");
        if (totalCharges.isBlank() && customer.getTenure() == 0) {
            totalCharges = "0";
        }
        customer.setTotalCharges(doubleInRange(totalCharges, "TotalCharges", 0, 60000));
        return customer;
    }

    private String requireText(String value, String column) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("blank " + column);
        }
        return value;
    }

    private String oneOf(String value, Set<String> allowed, String column) {
        requireText(value, column);
        if (!allowed.contains(value)) {
            throw new IllegalArgumentException(
                    "invalid " + column + " \"" + value + "\" (allowed: " + allowed + ")");
        }
        return value;
    }

    private int intInRange(String value, String column, int min, int max) {
        requireText(value, column);
        int parsed;
        try {
            parsed = Integer.parseInt(value);
        }
        catch (NumberFormatException exc) {
            throw new IllegalArgumentException("non-numeric " + column + " \"" + value + "\"");
        }
        if (parsed < min || parsed > max) {
            throw new IllegalArgumentException(
                    column + " " + parsed + " outside allowed range " + min + "-" + max);
        }
        return parsed;
    }

    private double doubleInRange(String value, String column, double min, double max) {
        requireText(value, column);
        double parsed;
        try {
            // stricter than Double.parseDouble, which accepts "NaN" and "5d"
            parsed = new BigDecimal(value).doubleValue();
        }
        catch (NumberFormatException exc) {
            throw new IllegalArgumentException("non-numeric " + column + " \"" + value + "\"");
        }
        if (parsed < min || parsed > max) {
            throw new IllegalArgumentException(
                    column + " " + parsed + " outside allowed range " + min + "-" + max);
        }
        return parsed;
    }
}
