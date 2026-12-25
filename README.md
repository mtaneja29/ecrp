# Engage Customer Retention Platform (ECRP)

[![Build and test](https://github.com/mtaneja29/ecrp/actions/workflows/build.yml/badge.svg)](https://github.com/mtaneja29/ecrp/actions/workflows/build.yml)

A churn prediction and retention platform for telecom companies. A company uploads its
customer data, a machine-learning model scores every customer's churn risk, and a dashboard
surfaces the at-risk list where an agent reviews each flagged customer and takes retention
action.

Built during an internship. Currently runs locally; a hosted demo is in progress.

## Architecture

Two services around one database:

```mermaid
flowchart LR
    Browser[Browser / agent] -->|HTML pages| Spring
    Spring[Spring Boot :8080<br/>controllers, services, MySQL] -->|POST /predict-batch JSON| ML
    ML[FastAPI :8000<br/>scikit-learn model] --> Spring
    External[External systems] -->|REST /api + Swagger| Spring
```

- **Spring Boot (`backend/`, :8080)** — owns customer data, the scoring workflow, and the
  Thymeleaf UI. Also exposes a JSON REST API (`/api`) documented with Swagger.
- **FastAPI ML service (`ml-service/`, :8000)** — serves the scikit-learn churn model over
  HTTP with request validation and batch scoring.
- **MySQL** — stores uploaded customers and their prediction results.

The two talk over HTTP/JSON, so either side can be developed, retrained, or deployed
independently.

## Repository layout

```
├── ml-service/          Python: model training + FastAPI serving
│   ├── train.py             trains and selects the model
│   ├── app.py               FastAPI service (/predict, /predict-batch, /health)
│   ├── factors.py           groups the model's inputs into the reasons agents see
│   ├── churn_model.joblib   trained pipeline
│   ├── model_meta.json      model version + metrics
│   ├── requirements.txt
│   └── *.csv                training data + demo upload file
├── backend/             Spring Boot application (Java 21, Maven wrapper)
├── database/            MySQL user + database setup script
├── docs/
│   └── MODEL.md         detailed model documentation
└── README.md
```

## Tech stack

Java 21 · Spring Boot 4 · Spring Security · Spring Data JPA · Thymeleaf · MySQL · Flyway ·
springdoc-openapi (Swagger) · Python 3.12 · FastAPI · scikit-learn · pandas.

## Getting started

### Prerequisites

- Java 21 (e.g. Eclipse Temurin). Maven is not needed; the repo includes the Maven wrapper.
- Python 3.12+
- MySQL Server 8 (MySQL Workbench is handy for step 1)

### 1. Create the database

In MySQL Workbench, connect as `root`, open `database/churnpredictor-setup.sql`, replace
`pick_a_password` with a password of your choice, and run the whole script. It creates the
`churnpredictor` database and a user of the same name. Don't save the edited file, so your
password stays out of git.

The backend creates the tables itself when it first starts.

**Updating from an earlier version?** Keep your database and your `application.properties`; the
backend updates the tables and keeps your data. Only add the three `ecrp.*-password` lines from the
template to your `application.properties`, or nobody can log in. Then restart both services and
click *Re-run predictions* once, so that every customer gets the reasons for their score.

### 2. Configure the backend

Copy the template and put the password from step 1 into `spring.datasource.password`:

```bash
cp backend/src/main/resources/application.properties.example backend/src/main/resources/application.properties
```

In the same file, choose passwords for the three logins (plain letters and digits). If you leave
one blank, that account doesn't exist. To change a password later, edit it here and restart.

| Username | Can do |
|---|---|
| `admin` | everything, including uploading a file and clearing all data |
| `agent` | view customers, unflag them and re-run predictions |
| `demo` | view customers and unflag them |

`application.properties` is gitignored, so the passwords are never committed.

### 3. Start the ML service (port 8000)

```bash
cd ml-service
pip install -r requirements.txt
uvicorn app:app --port 8000
```

The trained model (`churn_model.joblib`) is committed, so no training is needed. To retrain
it, run `python train.py`. Check it is up at http://127.0.0.1:8000/health.

### 4. Start the backend (port 8080)

```bash
cd backend
./mvnw spring-boot:run        # Windows: mvnw.cmd spring-boot:run
```

Or open the `backend` folder in IntelliJ IDEA and run `EcrpApplication`.

### 5. Try it

Open http://localhost:8080/ and log in as `admin`. With an empty database you land on the upload
page. Upload `ml-service/dummy-customers.csv` (38 valid rows + 2 intentionally invalid, to show
upload validation) and the dashboard fills with scored customers. Log in as `agent` or `demo` to
see what the other roles can do.

### Troubleshooting

| Error | Cause |
|---|---|
| `release version 21 not supported` | The build is using an older JDK; point it at Java 21. |
| `Access denied for user 'churnpredictor'` | The password in `application.properties` doesn't match step 1. |
| `Communications link failure` | MySQL isn't running. |
| The login page refuses the right password | The account's password in `application.properties` is missing or blank, or the backend wasn't restarted after a change. |
| Scan fails with "the ML service is unreachable" | The ML service from step 3 isn't running. |

### Running the tests

```bash
cd ml-service && pip install -r requirements-dev.txt && pytest
cd backend && ./mvnw verify
```

The backend tests that need a real MySQL are skipped by default. To run them too, start a
throwaway MySQL on port 3307 (user `root`, no password) and set `ECRP_DB_TESTS=true`. They
delete data, so they only ever use that port and their own `ecrp_test` database.

GitHub Actions runs everything on every pull request and every push to `main`.

## Features

- Login with three roles (admin, agent, demo) for the pages and the API. The log shows who
  uploaded, scanned, cleared or unflagged.
- CSV upload with row-level validation and a load receipt (received / loaded / skipped with
  reasons). A new upload replaces the current dataset, all or nothing: a file that can't be
  used changes nothing.
- Automatic churn scoring after upload via batch calls to the ML service.
- Re-running predictions keeps agents' decisions, and keeps the old scores if the ML service
  is down.
- Dashboard: risk summary cards, risk-band filter tabs, server-side pagination, per-customer
  action status.
- Per-customer review page: full profile, churn probability, the model's own reasons for the
  score, and an unflag action.
- Revenue at risk per risk band, and a history of who unflagged a customer and when (API only
  for now).
- Graceful degradation and input validation on both services.

## API documentation

A static REST API reference is in [docs/API.md](docs/API.md). With the app running,
interactive docs are also available at:

- **Swagger UI:** http://localhost:8080/swagger-ui/index.html (log in first)
- **ML service (FastAPI) docs:** http://localhost:8000/docs

## Model

The churn model (feature set, preprocessing, model selection, metrics, and serving) is
documented in full in [docs/MODEL.md](docs/MODEL.md).

## Roadmap

Planned integrations (LLM-assisted retention workflow, model retraining, hardening, cloud
deployment) are described in [docs/ROADMAP.md](docs/ROADMAP.md).
