import json
from pathlib import Path
from typing import List, Literal

import joblib
import pandas as pd
from fastapi import FastAPI
from pydantic import BaseModel, Field

app = FastAPI(title="ECRP ML Service")

# files are found next to this script, so the service starts from any working folder
BASE_DIR = Path(__file__).resolve().parent

# loaded once at startup, not per request
model = joblib.load(BASE_DIR / "churn_model.joblib")
with open(BASE_DIR / "model_meta.json") as f:
    META = json.load(f)

YES_NO = Literal["Yes", "No"]
INTERNET_ADDON = Literal["Yes", "No", "No internet service"]


# exactly the 17 features the model was trained on. Pydantic ignores extra fields by
# default, so the Java backend can keep sending gender and TotalCharges safely.
class CustomerFeatures(BaseModel):
    tenure: int = Field(ge=0, le=120)
    MonthlyCharges: float = Field(ge=0, le=500)
    SeniorCitizen: Literal[0, 1]
    Partner: YES_NO
    Dependents: YES_NO
    PhoneService: YES_NO
    MultipleLines: Literal["Yes", "No", "No phone service"]
    InternetService: Literal["DSL", "Fiber optic", "No"]
    OnlineSecurity: INTERNET_ADDON
    OnlineBackup: INTERNET_ADDON
    DeviceProtection: INTERNET_ADDON
    TechSupport: INTERNET_ADDON
    StreamingTV: INTERNET_ADDON
    StreamingMovies: INTERNET_ADDON
    Contract: Literal["Month-to-month", "One year", "Two year"]
    PaperlessBilling: YES_NO
    PaymentMethod: Literal["Electronic check", "Mailed check",
                           "Bank transfer (automatic)", "Credit card (automatic)"]


def band(prob: float) -> str:
    # cut-offs come from training (half and double the base churn rate), not hard-coded here
    bands = META["risk_bands"]
    if prob < bands["low_below"]:
        return "LOW"
    if prob >= bands["high_from"]:
        return "HIGH"
    return "MEDIUM"


def score(rows: List[CustomerFeatures]) -> list[dict]:
    if not rows:
        return []
    frame = pd.DataFrame([r.model_dump() for r in rows])
    probs = model.predict_proba(frame)[:, 1]
    results = []
    for p in probs:
        # 3 decimals is exactly what the dashboard shows (e.g. 53.0%), and the band is
        # computed from that same value, so a "53.0%" customer is always HIGH
        prob = round(float(p), 3)
        results.append({"churn_probability": prob, "risk_band": band(prob)})
    return results


@app.get("/health")
def health():
    return {"status": "ok",
            "model_version": META["model_version"],
            "algorithm": META["algorithm"],
            "risk_bands": META["risk_bands"]}


@app.post("/predict")
def predict(customer: CustomerFeatures):
    return score([customer])[0]


@app.post("/predict-batch")
def predict_batch(customers: List[CustomerFeatures]):
    return score(customers)
