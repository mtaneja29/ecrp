package io.github.mtaneja29.ecrp.service;

import java.net.http.HttpClient;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.data.domain.Limit;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import io.github.mtaneja29.ecrp.dao.CustomerRepository;
import io.github.mtaneja29.ecrp.dao.ScoreDao;
import io.github.mtaneja29.ecrp.entity.Customer;
import io.github.mtaneja29.ecrp.entity.RiskBand;

@Service
public class ScanServiceImpl implements ScanService {

    private static final Logger log = LoggerFactory.getLogger(ScanServiceImpl.class);

    // customers scored and saved at a time, so a huge table never has to fit in memory.
    // The ML service refuses bigger batches (MAX_BATCH in app.py): change both together
    private static final int CHUNK_SIZE = 20_000;

    // matches the ML service's JSON exactly
    private record Prediction(double churn_probability, RiskBand risk_band, List<String> reasons) {}

    private final CustomerRepository customerRepository;
    private final ScoreDao scoreDao;
    private final DataLock dataLock;
    private final RestClient restClient;

    @Autowired
    public ScanServiceImpl(CustomerRepository theCustomerRepository,
                           ScoreDao theScoreDao,
                           DataLock theDataLock,
                           @Value("${churn.api.base-url}") String theBaseUrl) {
        customerRepository = theCustomerRepository;
        scoreDao = theScoreDao;
        dataLock = theDataLock;

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        // a batch of thousands of rows needs far more headroom than a single prediction
        requestFactory.setReadTimeout(Duration.ofSeconds(30));

        restClient = RestClient.builder()
                .baseUrl(theBaseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public int scanAll() {
        dataLock.acquire();
        try {
            int scored = scoreEveryone();
            log.info("Scan by {} finished: {} customers scored", CurrentUser.name(), scored);
            return scored;
        }
        catch (RuntimeException exc) {
            // logged here, because an upload carries on when the scan after it fails
            log.warn("Scan failed", exc);
            throw exc;
        }
        finally {
            dataLock.release();
        }
    }

    // scores in chunks so memory stays flat at 3M+ rows. Each finished chunk is saved, so if
    // the ML service dies mid-scan nothing is lost and a re-scan simply reruns.
    private int scoreEveryone() {
        Instant now = Instant.now();
        int scored = 0;
        long lastId = 0;
        while (true) {
            List<Customer> chunk = customerRepository
                    .findByIdGreaterThanOrderByIdAsc(lastId, Limit.of(CHUNK_SIZE));
            if (chunk.isEmpty()) {
                break;
            }
            scored += scoreChunk(chunk, now);
            lastId = chunk.get(chunk.size() - 1).getId();
        }
        return scored;
    }

    private int scoreChunk(List<Customer> chunk, Instant assessedAt) {
        List<Map<String, Object>> payload = chunk.stream()
                .map(this::toFeatures)
                .toList();

        List<Prediction> predictions = askMlService(payload);
        if (predictions == null || predictions.size() != chunk.size()) {
            throw new MlServiceException("the ML service returned "
                    + (predictions == null ? 0 : predictions.size())
                    + " predictions for " + chunk.size() + " customers.");
        }
        if (predictions.stream().anyMatch(prediction -> prediction == null
                || prediction.risk_band() == null || prediction.reasons() == null)) {
            throw new MlServiceException("the ML service sent a prediction without a risk band or reasons.");
        }

        // same order in = same order out, so index i pairs customer with prediction
        List<Object[]> scores = new ArrayList<>(chunk.size());
        for (int i = 0; i < chunk.size(); i++) {
            scores.add(new Object[] {
                    chunk.get(i).getId(),
                    predictions.get(i).churn_probability(),
                    predictions.get(i).risk_band().name(), // plain SQL needs the text, not the enum
                    String.join("\n", predictions.get(i).reasons()),
                    Timestamp.from(assessedAt)});
        }

        scoreDao.saveScores(scores);
        return scores.size();
    }

    // turns RestClient's exceptions into our own, so no other class needs to know how the ML service is called
    private List<Prediction> askMlService(List<Map<String, Object>> payload) {
        try {
            return restClient.post()
                    .uri("/predict-batch")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<Prediction>>() {});
        }
        catch (ResourceAccessException exc) {
            throw new MlServiceUnreachableException(exc);
        }
        catch (RestClientResponseException exc) {
            // exc is left out on purpose: its text quotes the whole answer, and customer data must never reach the log
            throw new MlServiceException("the ML service rejected the request (HTTP "
                    + exc.getStatusCode().value() + ").");
        }
        catch (RestClientException exc) {
            throw new MlServiceException("the ML service sent an answer that can't be read.", exc);
        }
    }

    // entity (Java camelCase) -> ML service field names; lives here and only here
    private Map<String, Object> toFeatures(Customer customer) {
        Map<String, Object> features = new LinkedHashMap<>();
        features.put("tenure", customer.getTenure());
        features.put("MonthlyCharges", customer.getMonthlyCharges());
        features.put("TotalCharges", customer.getTotalCharges());
        features.put("SeniorCitizen", customer.getSeniorCitizen());
        features.put("gender", customer.getGender());
        features.put("Partner", customer.getPartner());
        features.put("Dependents", customer.getDependents());
        features.put("PhoneService", customer.getPhoneService());
        features.put("MultipleLines", customer.getMultipleLines());
        features.put("InternetService", customer.getInternetService());
        features.put("OnlineSecurity", customer.getOnlineSecurity());
        features.put("OnlineBackup", customer.getOnlineBackup());
        features.put("DeviceProtection", customer.getDeviceProtection());
        features.put("TechSupport", customer.getTechSupport());
        features.put("StreamingTV", customer.getStreamingTv());
        features.put("StreamingMovies", customer.getStreamingMovies());
        features.put("Contract", customer.getContract());
        features.put("PaperlessBilling", customer.getPaperlessBilling());
        features.put("PaymentMethod", customer.getPaymentMethod());
        return features;
    }
}
