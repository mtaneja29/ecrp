package io.github.mtaneja29.ecrp;

import java.nio.charset.StandardCharsets;

import org.springframework.mock.web.MockMultipartFile;

/** Builds small customer files for tests. */
public final class TestCsv {

    public static final String HEADER = "customerID,gender,SeniorCitizen,Partner,Dependents,tenure,"
            + "PhoneService,MultipleLines,InternetService,OnlineSecurity,OnlineBackup,DeviceProtection,"
            + "TechSupport,StreamingTV,StreamingMovies,Contract,PaperlessBilling,PaymentMethod,"
            + "MonthlyCharges,TotalCharges\n";

    private TestCsv() {
    }

    public static String row(String id, String tenure, String totalCharges) {
        return id + ",Female,0,Yes,No," + tenure + ",Yes,No,DSL,No,Yes,No,No,No,No,"
                + "Month-to-month,Yes,Electronic check,29.85," + totalCharges + "\n";
    }

    public static MockMultipartFile file(String text) {
        return new MockMultipartFile("file", "customers.csv", "text/csv",
                text.getBytes(StandardCharsets.UTF_8));
    }
}
