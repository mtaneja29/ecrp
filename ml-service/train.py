import json
from pathlib import Path

import joblib
import pandas as pd
from sklearn.compose import ColumnTransformer
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import roc_auc_score
from sklearn.model_selection import train_test_split
from sklearn.pipeline import Pipeline
from sklearn.preprocessing import OneHotEncoder, StandardScaler

from factors import factor_parts

# gender is dropped because it adds no signal and should not drive a business decision.
# TotalCharges is dropped because it is roughly tenure * MonthlyCharges (and blank for
# brand-new customers), so it repeats information the model already has.
NUMERIC = ["tenure", "MonthlyCharges", "SeniorCitizen"]
CATEGORICAL = [
    "Partner", "Dependents", "PhoneService", "MultipleLines",
    "InternetService", "OnlineSecurity", "OnlineBackup", "DeviceProtection",
    "TechSupport", "StreamingTV", "StreamingMovies", "Contract",
    "PaperlessBilling", "PaymentMethod",
]
MODEL_VERSION = "3.0"
RANDOM_STATE = 42
BASE_DIR = Path(__file__).resolve().parent


def build_pipeline():
    preprocess = ColumnTransformer([
        ("num", StandardScaler(), NUMERIC),
        ("cat", OneHotEncoder(handle_unknown="ignore"), CATEGORICAL),
    ])
    # No class_weight: "balanced" pushes every probability upward, so agents would see
    # inflated churn chances. Plain LR keeps probabilities close to real churn rates.
    return Pipeline([("prep", preprocess), ("clf", LogisticRegression(max_iter=2000))])


# same rule as band() in app.py - change both together
def band(prob, low_below, high_from):
    if prob < low_below:
        return "LOW"
    if prob >= high_from:
        return "HIGH"
    return "MEDIUM"


df = pd.read_csv(BASE_DIR / "Telco-Customer-Churn.csv")
X = df[NUMERIC + CATEGORICAL]
y = df["Churn"].map({"Yes": 1, "No": 0})

# Bands are relative to the overall churn rate: half of it is LOW, double of it is HIGH.
base_rate = float(y.mean())
low_below = round(base_rate / 2, 2)
high_from = round(base_rate * 2, 2)

# 1) Evaluate: train on 80%, measure on the 20% the model has never seen.
X_train, X_test, y_train, y_test = train_test_split(
    X, y, test_size=0.2, stratify=y, random_state=RANDOM_STATE
)
model = build_pipeline().fit(X_train, y_train)
test_prob = model.predict_proba(X_test)[:, 1]
roc_auc = roc_auc_score(y_test, test_prob)

# 3 decimals = the precision agents see (e.g. 53.0%), same rounding as app.py
test = pd.DataFrame({"churned": y_test.values, "prob": [round(float(p), 3) for p in test_prob]})
test["band"] = [band(p, low_below, high_from) for p in test["prob"]]

print(f"Test rows: {len(test)}   ROC-AUC: {roc_auc:.4f}")
print(f"Bands: LOW < {low_below}, HIGH >= {high_from} (base churn rate {base_rate:.4f})")
print(f"{'band':<8}{'customers':>10}{'actual churn rate':>20}")
bands = {}
for name in ["LOW", "MEDIUM", "HIGH"]:
    rows = test[test["band"] == name]
    rate = rows["churned"].mean() if len(rows) else 0.0  # avoid NaN if a band is empty
    bands[name] = {"customers": len(rows), "churn_rate": round(float(rate), 4)}
    print(f"{name:<8}{len(rows):>10}{rate:>20.4f}")
churners = test[test["churned"] == 1]
high_share = (churners["band"] == "HIGH").mean()
print(f"Share of test churners in HIGH: {high_share:.4f}")

# 2) Save: refit on every row so the deployed model learns from all available data.
final_model = build_pipeline().fit(X, y)
joblib.dump(final_model, BASE_DIR / "churn_model.joblib")

# What an average customer gets from each factor, in log-odds. app.py compares every
# customer with this to find the reasons.
average_parts = {factor: round(float(part), 4)
                 for factor, part in factor_parts(final_model, X).mean().items()}

meta = {
    "model_version": MODEL_VERSION,
    "algorithm": "logistic_regression",
    "trained_rows": len(df),
    "base_churn_rate": round(base_rate, 4),
    "risk_bands": {"low_below": low_below, "high_from": high_from},
    "test_evaluation": {
        "test_rows": len(test),
        "roc_auc": round(float(roc_auc), 4),
        "bands": bands,
        "high_band_share_of_churners": round(float(high_share), 4),
    },
    "average_parts": average_parts,
    "numeric_features": NUMERIC,
    "categorical_features": CATEGORICAL,
}
with open(BASE_DIR / "model_meta.json", "w") as f:
    json.dump(meta, f, indent=2)
print("Saved churn_model.joblib and model_meta.json")
