from fastapi.testclient import TestClient

from app import META, CustomerFeatures, app, band

# TestClient calls the FastAPI app directly, in-process: no server or port needed
client = TestClient(app)

VALID_CUSTOMER = {
    "tenure": 3,
    "MonthlyCharges": 94.9,
    "TotalCharges": 284.7,
    "SeniorCitizen": 0,
    "gender": "Female",
    "Partner": "No",
    "Dependents": "No",
    "PhoneService": "Yes",
    "MultipleLines": "No",
    "InternetService": "Fiber optic",
    "OnlineSecurity": "No",
    "OnlineBackup": "No",
    "DeviceProtection": "No",
    "TechSupport": "No",
    "StreamingTV": "Yes",
    "StreamingMovies": "Yes",
    "Contract": "Month-to-month",
    "PaperlessBilling": "Yes",
    "PaymentMethod": "Electronic check",
}


def test_health_reports_ok_and_model_version():
    response = client.get("/health")

    assert response.status_code == 200
    body = response.json()
    assert body["status"] == "ok"
    assert body["model_version"]


def test_predict_returns_probability_and_band():
    response = client.post("/predict", json=VALID_CUSTOMER)

    assert response.status_code == 200
    body = response.json()
    assert 0.0 <= body["churn_probability"] <= 1.0
    assert body["risk_band"] in {"LOW", "MEDIUM", "HIGH"}


def test_predict_rejects_unknown_category():
    bad_customer = {**VALID_CUSTOMER, "Contract": "Weekly"}

    response = client.post("/predict", json=bad_customer)

    # 422 = FastAPI rejected the input before it reached the model
    assert response.status_code == 422


def test_predict_batch_keeps_order():
    # the Spring backend pairs results with customers by position, so order must hold
    loyal = {**VALID_CUSTOMER, "tenure": 70, "Contract": "Two year",
             "PaymentMethod": "Credit card (automatic)", "TotalCharges": 6643.0}
    customers = [VALID_CUSTOMER, loyal, VALID_CUSTOMER]

    response = client.post("/predict-batch", json=customers)

    assert response.status_code == 200
    results = response.json()
    assert len(results) == 3
    single = [client.post("/predict", json=c).json() for c in customers]
    assert results == single


def test_request_fields_match_model_features():
    # protects against the API and the trained model drifting apart on feature names
    model_features = set(META["numeric_features"]) | set(META["categorical_features"])

    assert set(CustomerFeatures.model_fields) == model_features


def test_band_edges_follow_meta():
    # protects the LOW/MEDIUM/HIGH cut-offs: < low_below is LOW, >= high_from is HIGH
    low, high = META["risk_bands"]["low_below"], META["risk_bands"]["high_from"]

    assert band(low - 0.001) == "LOW"
    assert band(low) == "MEDIUM"
    assert band(high - 0.001) == "MEDIUM"
    assert band(high) == "HIGH"


def test_extra_fields_are_ignored():
    # protects the Java backend, which still sends gender and TotalCharges
    without_extras = {k: v for k, v in VALID_CUSTOMER.items()
                      if k not in ("gender", "TotalCharges")}
    other_gender = {**VALID_CUSTOMER, "gender": "Male", "TotalCharges": 1.0}

    responses = [client.post("/predict", json=c)
                 for c in (VALID_CUSTOMER, without_extras, other_gender)]

    assert all(r.status_code == 200 for r in responses)
    results = [r.json() for r in responses]
    assert results[0] == results[1] == results[2]


def test_health_reports_risk_bands():
    # protects the band cut-offs the backend and UI read from /health
    response = client.get("/health")

    assert response.status_code == 200
    assert response.json()["risk_bands"] == META["risk_bands"]


def test_empty_batch_returns_empty_list():
    # an empty request should get an empty answer, not a server error
    response = client.post("/predict-batch", json=[])

    assert response.status_code == 200
    assert response.json() == []
