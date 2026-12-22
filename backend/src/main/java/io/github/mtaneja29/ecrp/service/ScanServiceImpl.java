package io.github.mtaneja29.ecrp.service;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.data.domain.Limit;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import io.github.mtaneja29.ecrp.dao.CustomerRepository;
import io.github.mtaneja29.ecrp.dao.ScoreDao;
import io.github.mtaneja29.ecrp.entity.Customer;

@Service
public class ScanServiceImpl implements ScanService {

    private CustomerRepository customerRepository;
    private ScoreDao scoreDao;
    private DataLock dataLock;
    private RestClient restClient;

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

    // how many customers to score and save per round-trip; bounds memory at any dataset size
    private static final int CHUNK_SIZE = 20_000;

    // matches the ML service's JSON exactly
    private record Prediction(double churn_probability, String risk_band) {}

    @Override
    public int scanAll() {
        dataLock.acquire();
        try {
            return scoreEveryone();
        }
        finally {
            dataLock.release();
        }
    }

    // scores in chunks so memory stays flat at 3M+ rows. Each finished chunk is saved, so if
    // the ML service dies mid-scan nothing is lost and a re-scan simply reruns.
    private int scoreEveryone() {
        LocalDateTime now = LocalDateTime.now();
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

    private int scoreChunk(List<Customer> chunk, LocalDateTime assessedAt) {
        List<Map<String, Object>> payload = chunk.stream()
                .map(this::toFeatures)
                .toList();

        List<Prediction> predictions = restClient.post()
                .uri("/predict-batch")
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(new ParameterizedTypeReference<List<Prediction>>() {});

        if (predictions == null || predictions.size() != chunk.size()) {
            throw new IllegalStateException("ML service returned "
                    + (predictions == null ? 0 : predictions.size())
                    + " predictions for " + chunk.size() + " customers");
        }

        // same order in = same order out, so index i pairs customer with prediction
        List<Object[]> scores = new ArrayList<>(chunk.size());
        for (int i = 0; i < chunk.size(); i++) {
            scores.add(new Object[] {
                    chunk.get(i).getId(),
                    predictions.get(i).churn_probability(),
                    predictions.get(i).risk_band(),
                    assessedAt});
        }

        scoreDao.saveScores(scores);
        return scores.size();
    }

    // entity (Java camelCase) -> ML service field names; lives here and only here
    private Map<String, Object> toFeatures(Customer c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("tenure", c.getTenure());
        m.put("MonthlyCharges", c.getMonthlyCharges());
        m.put("TotalCharges", c.getTotalCharges());
        m.put("SeniorCitizen", c.getSeniorCitizen());
        m.put("gender", c.getGender());
        m.put("Partner", c.getPartner());
        m.put("Dependents", c.getDependents());
        m.put("PhoneService", c.getPhoneService());
        m.put("MultipleLines", c.getMultipleLines());
        m.put("InternetService", c.getInternetService());
        m.put("OnlineSecurity", c.getOnlineSecurity());
        m.put("OnlineBackup", c.getOnlineBackup());
        m.put("DeviceProtection", c.getDeviceProtection());
        m.put("TechSupport", c.getTechSupport());
        m.put("StreamingTV", c.getStreamingTv());
        m.put("StreamingMovies", c.getStreamingMovies());
        m.put("Contract", c.getContract());
        m.put("PaperlessBilling", c.getPaperlessBilling());
        m.put("PaymentMethod", c.getPaymentMethod());
        return m;
    }
}
