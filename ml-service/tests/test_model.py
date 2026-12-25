from pathlib import Path

import pandas as pd
import pytest

from app import META, band, model
from factors import factor_parts

CSV_PATH = Path(__file__).resolve().parent.parent / "Telco-Customer-Churn.csv"


@pytest.fixture(scope="module")
def scored():
    # every Telco customer with the model's churn probability and the real outcome.
    # note: these rows were used to train the saved model, so this is a sanity check,
    # not a held-out test
    data = pd.read_csv(CSV_PATH)
    features = data[META["numeric_features"] + META["categorical_features"]]
    return pd.DataFrame({
        "prob": model.predict_proba(features)[:, 1],
        "churned": (data["Churn"] == "Yes").astype(int),
    })


def test_mean_prediction_matches_churn_rate(scored):
    # guard against re-adding class weighting, which inflates every probability
    assert abs(scored["prob"].mean() - scored["churned"].mean()) < 0.02


def test_predictions_are_calibrated_in_groups(scored):
    # a predicted 30% should mean about 30% of those customers really churned
    # rank first so ties cannot make the 5 groups unequal in size
    group_ids = pd.qcut(scored["prob"].rank(method="first"), 5, labels=False)

    groups = scored.groupby(group_ids).mean()

    assert ((groups["prob"] - groups["churned"]).abs() < 0.05).all()


def test_higher_bands_churn_more(scored):
    # the bands are only useful if HIGH customers really churn more than MEDIUM, and MEDIUM than LOW
    bands = scored["prob"].map(lambda p: band(round(p, 3)))

    rate = scored.groupby(bands)["churned"].mean()

    assert rate["HIGH"] > rate["MEDIUM"] > rate["LOW"]


def test_factor_parts_add_up_to_the_model_score():
    # the reasons are only honest if the parts really are the model's own score (its log-odds)
    data = pd.read_csv(CSV_PATH)
    parts = factor_parts(model, data)

    total = parts.sum(axis=1) + model["clf"].intercept_[0]

    assert total.to_numpy() == pytest.approx(model.decision_function(data))
    # fails if the model is retrained but model_meta.json is not updated with it
    assert parts.mean().to_dict() == pytest.approx(META["average_parts"], abs=0.001)
