from fastapi.testclient import TestClient

from app import app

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
