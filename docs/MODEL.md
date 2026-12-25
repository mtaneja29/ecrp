# ECRP — Model Documentation

Reference documentation for the machine-learning model behind the Engage Customer Retention
Platform (ECRP), a telecom
churn-prediction platform. This describes the model as it currently exists: the data it was
trained on, how it is built, why it was chosen, how it performs, and how it is served.

The model is trained offline by `train.py` and served over HTTP by `app.py` (FastAPI). The
Spring Boot application consumes it but is out of scope for this document.

---

## 1. Overview

The model estimates the probability that a telecom customer will churn (cancel service),
given a snapshot of their account attributes. It is a binary classifier that outputs a
churn probability between 0 and 1, which the serving layer buckets into LOW / MEDIUM / HIGH
risk bands.

- **Type:** binary classification (logistic regression)
- **Library:** scikit-learn 1.8
- **Artifact:** `churn_model.joblib` (a complete preprocessing + model pipeline)
- **Version:** `3.0` (recorded in `model_meta.json`)

### Intended use

**For:** helping retention agents decide which customers to contact first, and giving them a
starting point for the conversation. A person always makes the decision.

**Not for:**

- setting prices, refusing service, credit decisions, or anything else that can harm a customer;
- acting on a customer automatically, without a person looking at the case;
- a different company's customers without retraining and testing on that company's data (§12).

**Fairness:** `gender` is not used. `SeniorCitizen`, `Partner` and `Dependents` are used, so age
group and family situation do affect the score, and "Senior citizen without dependents" can appear
as a reason. The model's accuracy has not been compared between these groups. Do that before using
it on real customers.

---

## 2. Dataset

Trained on the **IBM Telco Customer Churn** dataset (`Telco-Customer-Churn.csv`), a widely
used public benchmark for churn modelling.

| Property | Value |
|---|---|
| Rows | 7,043 customers (all used, none dropped — see §4) |
| Target column | `Churn` (Yes/No), mapped to 1/0 |
| Class balance | 26.54% churn (imbalanced) |
| Evaluation split | 80% / 20%, stratified on the target, `random_state=42` |
| Saved model | refit on all 7,043 rows after evaluation |

Training happens in two steps. First the pipeline is trained on 80% of the rows and measured
on the other 20% (1,409 customers it has never seen); all metrics in this document come from
that step. Then the same pipeline is refit on all 7,043 rows and that version is saved, so
the deployed model learns from every available customer.

Stratification preserves the ~26.5% churn rate in both the training and test sets, so the
reported metrics are not distorted by an unrepresentative split.

The dataset is a stand-in. In production the same pipeline would be retrained on the telecom
company's own historical data; the Kaggle data proves the method.

---

## 3. Features

17 input features are used. `customerID` is excluded (an identifier carries no predictive
signal), and `Churn` is the target, not an input.

**Numeric (3):**

| Feature | Meaning |
|---|---|
| `tenure` | months the customer has been with the company |
| `MonthlyCharges` | current monthly bill |
| `SeniorCitizen` | 0 / 1 flag |

**Categorical (14):**
`Partner`, `Dependents`, `PhoneService`, `MultipleLines`, `InternetService`,
`OnlineSecurity`, `OnlineBackup`, `DeviceProtection`, `TechSupport`, `StreamingTV`,
`StreamingMovies`, `Contract`, `PaperlessBilling`, `PaymentMethod`.

After one-hot encoding, the 14 categorical features expand to 39 columns, giving **42 total
model inputs** (39 + the 3 numeric features).

**Two columns are deliberately left out:**

- **`gender`** adds no predictive value, and a retention decision should not depend on a
  customer's gender (fairness).
- **`TotalCharges`** is almost exactly `tenure × MonthlyCharges`, so it repeats information
  the model already has. It is also blank for brand-new customers (`tenure = 0`) who have not
  been billed yet.

---

## 4. Data cleaning

No cleaning is needed. The only messy column in the raw CSV is `TotalCharges` (stored as text,
with 11 blanks for brand-new customers), and the model no longer uses it. All 7,043 rows are
used as-is.

---

## 5. Preprocessing

Preprocessing is defined once as a `ColumnTransformer` and applied identically during
training and at serving time:

| Feature type | Transform | Rationale |
|---|---|---|
| Numeric | `StandardScaler` | rescales to mean 0 / std 1 so features on very different scales (e.g. `tenure` in months vs `MonthlyCharges` in dollars) are comparable; logistic regression converges poorly otherwise |
| Categorical | `OneHotEncoder(handle_unknown="ignore")` | one 0/1 column per category value, avoiding a false numeric ordering between categories; `handle_unknown="ignore"` encodes unseen category values as all-zeros instead of erroring, so a future upload with a novel value cannot break scoring |

---

## 6. The pipeline

The scaler, the encoder, and the classifier are combined into a single scikit-learn
`Pipeline` and serialized together as `churn_model.joblib`.

This is a deliberate correctness decision: because the same pipeline object performs
preprocessing at both training and serving time, the transformations applied to a live
customer are guaranteed identical to those applied during training. Training/serving skew —
a common source of silent model bugs — is structurally impossible unless the artifact itself
is replaced. The serving code hands the pipeline raw, named columns and never reimplements
scaling or encoding.

---

## 7. Model choice

The model is a plain `LogisticRegression(max_iter=2000)` with **no class weighting**.
Logistic regression is simple, fast, and every prediction can be explained through its
coefficients (§9).

**Why no class weighting.** `class_weight="balanced"` makes the model treat churners as more
important, but it also pushes every predicted probability upward, so the average predicted
churn ends up far above the real churn rate. Agents read these numbers as percentages
("this customer has a 40% chance of leaving"), so the probabilities need to be honest. Without
class weighting, the average predicted probability matches the real churn rate of about 26.5%.

---

## 8. Reading the metrics

The metrics are reported on the held-out 20% test set (1,409 customers).

- **ROC-AUC = 0.8394** measures ranking quality independent of any threshold — the
  probability that a random churner is scored higher than a random non-churner. 0.5 is a coin
  flip; 1.0 is perfect.

**Risk bands on the test set.** Each test customer is given a band (§11), and we check how
many of them actually churned:

| Band | Customers | Actual churn rate |
|---|---|---|
| LOW | 602 | 4.32% |
| MEDIUM | 530 | 31.32% |
| HIGH | 277 | 65.70% |

The bands separate customers clearly: about 1 in 25 LOW customers churned, against about 2 in
3 HIGH customers. The HIGH band holds **48.66% of all churners** in the test set, so an agent
working only the HIGH list reaches roughly half of the customers who are about to leave.

Accuracy is intentionally not used. With a 26.5% churn rate, a model that never predicts churn
scores ~74% accuracy while being useless.

---

## 9. What the model learned

Because logistic regression is linear, each model input has a single coefficient. A positive
coefficient pushes toward churn; a negative one pushes away; magnitude indicates strength
(comparable across numeric features because they are standardized). Each coefficient is a
*conditional* effect — the influence of that feature holding all the others fixed.

Two drivers are strong, stable, and intuitive:

| Coefficient | Feature | Meaning |
|---|---|---|
| −0.84 | `tenure` | the longer a customer has stayed, the less likely they are to leave |
| +0.57 | `Contract = Month-to-month` | no commitment, so leaving is easy |
| −0.77 | `Contract = Two year` | a long contract strongly suppresses churn |

Tenure is the strongest single signal, and contract length is the next strongest lever.

**Features we do not interpret one by one.** `MonthlyCharges`, `InternetService` and the
add-on service columns (`OnlineSecurity`, `StreamingTV`, etc.) are strongly related to each
other — a customer's bill is largely the sum of the services they have. When features overlap
like this, the model can split their shared signal between them in different ways, and the
individual coefficients (even their signs) can change from one training run to the next. They
still help the prediction as a group, but their individual coefficients are not read as
standalone effects. The reasons shown to agents (§11) follow the same rule: they use these columns
only added up as one group.

---

## 10. Training (`train.py`)

Running `python train.py`:

1. Loads the CSV and selects the 17 features (§3).
2. Computes the overall churn rate and the risk-band cut-offs from it (§11).
3. Splits train/test 80/20 (§2), trains on the 80%, and prints the test ROC-AUC and the
   per-band table (§8).
4. Refits the same pipeline on all 7,043 rows.
5. Works out what the average customer gets from each factor, which the reasons need (§11).
6. Writes two artifacts:
   - `churn_model.joblib` — the refit pipeline.
   - `model_meta.json` — version, algorithm, row count, churn rate, band cut-offs, test
     metrics, the average part of each factor, and the feature lists.

Retraining is an explicit offline action. The model does not learn from data uploaded through
the application — uploaded customers have no churn outcome, so there is nothing to learn from;
they are scored (inference), not trained on.

---

## 11. Serving (`app.py`)

A FastAPI service loads `churn_model.joblib` and `model_meta.json` once at startup and exposes
three endpoints:

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/predict` | score a single customer |
| POST | `/predict-batch` | score a list of customers in one call |
| GET | `/health` | service status, model version/algorithm, and risk-band cut-offs |

With the service running, FastAPI auto-generates interactive Swagger documentation for these
endpoints at **http://localhost:8000/docs** (and the raw OpenAPI spec at `/openapi.json`).

**Input validation.** Requests are validated by a Pydantic model covering the 17 model
features before they reach the model:

- Categorical fields use `Literal` whitelists (e.g. `Contract` must be one of
  `Month-to-month`, `One year`, `Two year`); an invalid value returns HTTP 422 with the
  allowed values.
- Numeric fields are range-checked: `tenure` 0–120, `MonthlyCharges` 0–500; `SeniorCitizen`
  must be 0 or 1.
- NaN and Infinity are refused, and a batch can hold at most 20,000 customers (the size of the
  chunks the backend sends).
- A 422 answer lists at most 5 problems, each with a `field` and a `message`. It never repeats
  the customer's values, so they cannot end up in a log through an error message. (The
  automatic `/docs` page still shows FastAPI's standard error format.)
- Extra fields such as `gender` and `TotalCharges` are ignored, so the Spring Boot backend can
  keep sending them without errors.

**Batch scoring.** `/predict-batch` builds a single DataFrame from the request list and calls
`predict_proba` once. scikit-learn scores the whole table in one vectorized operation, so
thousands of customers are scored in roughly a second — the mechanism behind the
application's near-instant "score after upload".

**Risk bands.** The bands are set relative to the average churn rate (26.54%): **LOW is below
half of it, HIGH is at or above double it.** Rounded, that gives:

| Band | Probability |
|---|---|
| LOW | < 0.13 |
| MEDIUM | 0.13 – 0.53 |
| HIGH | ≥ 0.53 |

`train.py` computes these cut-offs and writes them to `model_meta.json`; `app.py` reads them
from there (nothing is hard-coded) and shows them on `/health`. The returned probability is
rounded to 3 decimal places, the precision the dashboard shows (e.g. 53.0%), and the band is
decided from that rounded value, so the band always matches the number the agent sees.

**Reasons.** Each score comes with up to three short reasons, strongest first:

```json
{"churn_probability": 0.58, "risk_band": "HIGH",
 "reasons": ["Newer customer than average: 0 months", "Month-to-month contract", "Pays by electronic check"]}
```

Logistic regression adds up `coefficient × input` for every input (plus a fixed starting value)
and turns that sum, the *log-odds*, into a probability. So the sum can be split into parts, and
each part shows what one thing added. `factors.py` groups the inputs into six factors: tenure,
contract, payment method, paperless billing, household (`SeniorCitizen`, `Partner`, `Dependents`)
and services (`MonthlyCharges` and all phone, internet and add-on columns).

A factor's effect is this customer's part minus the average part over the training customers. For
example, a month-to-month contract gives 0.57 and the average customer gets 0.11 from the contract,
so the effect is +0.46. Only effects of 0.1 or more are shown, so a customer can have no reasons.

How to read them:

- A reason compares the customer with the average customer. A LOW customer can still have one,
  when other factors pull the score down more.
- "Newer customer than average" means clearly newer than the average of 32 months. With this
  model it can appear up to 29 months.
- A reason says what raised the score. It does not prove why the customer would leave, or that
  changing it would make them stay.

---

## 12. Limitations & assumptions

- **Static model.** It scores new data but does not learn from it. Improving the model means
  rerunning `train.py`; there is no online/continuous learning.
- **Simple band rule.** The LOW/HIGH cut-offs (half / double the average churn rate) are easy
  to explain, but they are not tuned to how many customers agents can actually call or to the
  cost of a retention offer.
- **Demo data overlaps training data.** Every customer in the demo file
  `dummy-customers.csv` also appears in the training data, so scores on the demo file look
  better than they would on truly new customers. They are not a fair test of the model; the
  test-set figures in §8 are.
- **Benchmark data.** The IBM Telco dataset is realistic but curated and cleaner than
  real-world telecom data; it is a snapshot with no time dimension, so behavioural churn
  signals (declining usage, rising support contacts) are absent.
- **Interpretation caveat.** Coefficients are conditional effects, not standalone
  correlations, and overlapping service/charge features are not interpreted individually
  (see §9).
- **Reasons only explain the model.** They show what raised the score, not what the customer is
  thinking, and they leave out what lowered it.

---

## 13. Glossary

| Term | Meaning |
|---|---|
| **Pipeline** | preprocessing steps + model chained into one object, saved and loaded as a unit |
| **One-hot encoding** | one 0/1 column per category value; avoids implying a numeric order between categories |
| **StandardScaler** | rescales a numeric column to mean 0, standard deviation 1 |
| **Stratified split** | a train/test split that preserves the class ratio in both halves |
| **ROC-AUC** | probability a random churner is scored higher than a random non-churner; threshold-independent |
| **Base churn rate** | the share of customers in the training data who churned (26.54%); the risk bands are set relative to it |
| **Risk band** | LOW / MEDIUM / HIGH label derived from the churn probability (§11) |
| **predict_proba** | returns a probability (0–1) rather than a hard 0/1 decision |
| **Coefficient** | in logistic regression, a feature's learned weight; sign = direction, magnitude = strength |
| **Log-odds** | the sum logistic regression works with before turning it into a probability; above 0 means more than 50% |
| **Factor** | one or more related columns whose parts of the log-odds are added up to give a reason (§11) |
| **joblib** | scikit-learn's serialization format for saving/loading trained model objects |
