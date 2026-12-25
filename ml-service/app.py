import json
from pathlib import Path
from typing import Annotated, List, Literal

import joblib
import pandas as pd
from fastapi import FastAPI
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field

from factors import factor_parts

app = FastAPI(title="ECRP ML Service")

# files are found next to this script, so the service starts from any working folder
BASE_DIR = Path(__file__).resolve().parent

# loaded once at startup, not per request
model = joblib.load(BASE_DIR / "churn_model.joblib")
with open(BASE_DIR / "model_meta.json") as f:
    META = json.load(f)
AVERAGE_PARTS = pd.Series(META["average_parts"])

MAX_REASONS = 3
MIN_EFFECT = 0.1  # in log-odds; anything smaller is too weak to be worth showing
MAX_BATCH = 20_000  # the backend sends its customers in chunks of this size
MAX_PROBLEMS = 5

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


def reason_texts(c: CustomerFeatures) -> dict[str, str]:
    # built from the customer's own values, so a reason is always true for that customer
    months = "month" if c.tenure == 1 else "months"
    billing = "Paperless" if c.PaperlessBilling == "Yes" else "Paper"
    person = "Senior citizen" if c.SeniorCitizen else "Customer"
    dependents = "with" if c.Dependents == "Yes" else "without"
    internet = {"Fiber optic": "fiber optic", "DSL": "DSL", "No": "no"}[c.InternetService]
    return {
        "tenure": f"Newer customer than average: {c.tenure} {months}",
        "contract": f"{c.Contract} contract",
        "payment": f"Pays by {c.PaymentMethod.lower()}",
        "billing": f"{billing} billing",
        "household": f"{person} {dependents} dependents",
        "services": f"Services and bill: {internet} internet, {c.MonthlyCharges:.2f} a month",
    }


def top_reasons(customer: CustomerFeatures, effects: dict[str, float]) -> list[str]:
    strongest = sorted(effects, key=effects.get, reverse=True)[:MAX_REASONS]
    texts = reason_texts(customer)
    return [texts[factor] for factor in strongest if effects[factor] >= MIN_EFFECT]


def score(rows: List[CustomerFeatures]) -> list[dict]:
    if not rows:
        return []
    frame = pd.DataFrame([r.model_dump() for r in rows])
    probs = model.predict_proba(frame)[:, 1]
    # how far each factor pushes a customer above (+) or below (-) the average customer
    effects = (factor_parts(model, frame) - AVERAGE_PARTS).to_dict("records")
    results = []
    for row, p, row_effects in zip(rows, probs, effects):
        # 3 decimals is exactly what the dashboard shows (e.g. 53.0%), and the band is
        # computed from that same value, so a "53.0%" customer is always HIGH
        prob = round(float(p), 3)
        results.append({"churn_probability": prob, "risk_band": band(prob),
                        "reasons": top_reasons(row, row_effects)})
    return results


# replaces FastAPI's own 422 answer, which repeats the customer's values and has no size limit
@app.exception_handler(RequestValidationError)
def invalid_request(request, error):
    problems = [{"field": ".".join(str(part) for part in e["loc"]), "message": e["msg"]}
                for e in error.errors()[:MAX_PROBLEMS]]
    return JSONResponse(status_code=422, content={"detail": problems})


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
def predict_batch(customers: Annotated[List[CustomerFeatures], Field(max_length=MAX_BATCH)]):
    return score(customers)
