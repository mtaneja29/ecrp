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
│   ├── churn_model.joblib   trained pipeline
│   ├── model_meta.json      model version + metrics
│   ├── requirements.txt
│   └── *.csv                training data + demo upload file
├── backend/             Spring Boot application (Java 21, Maven wrapper)
├── database/            MySQL schema + user setup script
├── docs/
│   └── MODEL.md         detailed model documentation
└── README.md
```

## Tech stack

Java 21 · Spring Boot 4 · Spring Data JPA · Thymeleaf · MySQL · springdoc-openapi (Swagger) ·
Python 3.12 · FastAPI · scikit-learn · pandas.

## Getting started

### Prerequisites

- Java 21 (e.g. Eclipse Temurin). Maven is not needed; the repo includes the Maven wrapper.
- Python 3.12+
- MySQL Server 8 (MySQL Workbench is handy for step 1)

### 1. Create the database

In MySQL Workbench, connect as `root`, open `database/churnpredictor-setup.sql`, replace
`pick_a_password` with a password of your choice, and run the whole script. It creates the
`churnpredictor` database, a user of the same name, and the tables. Don't save the edited
file, so your password stays out of git.

### 2. Configure the backend

Copy the template and put the password from step 1 into `spring.datasource.password`:

```bash
cp backend/src/main/resources/application.properties.example backend/src/main/resources/application.properties
```

`application.properties` is gitignored, so the password is never committed.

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

Open http://localhost:8080/. With an empty database you land on the upload page. Upload
`ml-service/dummy-customers.csv` (38 valid rows + 2 intentionally invalid, to show upload
validation) and the dashboard fills with scored customers.

### Troubleshooting

| Error | Cause |
|---|---|
| `release version 21 not supported` | The build is using an older JDK; point it at Java 21. |
| `Access denied for user 'churnpredictor'` | The password in `application.properties` doesn't match step 1. |
| `Communications link failure` | MySQL isn't running. |
| Scan fails with "the ML service is unreachable" | The ML service from step 3 isn't running. |

### Running the tests

```bash
cd ml-service && pip install -r requirements-dev.txt && pytest
cd backend && ./mvnw verify
```

GitHub Actions runs both on every push and pull request.

## Features

- CSV upload with row-level validation and a load receipt (received / loaded / skipped with
  reasons); a new upload replaces the current dataset.
- Automatic churn scoring after upload via a single batch call to the ML service.
- Dashboard: risk summary cards, risk-band filter tabs, server-side pagination, per-customer
  action status.
- Per-customer review page: full profile, churn probability, the reasons the customer was
  flagged, and an unflag action.
- Graceful degradation and input validation on both services.

## API documentation

A static REST API reference is in [docs/API.md](docs/API.md). With the app running,
interactive docs are also available at:

- **Swagger UI:** http://localhost:8080/swagger-ui/index.html
- **ML service (FastAPI) docs:** http://localhost:8000/docs

## Model

The churn model (feature set, preprocessing, model selection, metrics, and serving) is
documented in full in [docs/MODEL.md](docs/MODEL.md).

## Roadmap

Planned integrations (LLM-assisted retention workflow, model retraining, security, cloud
deployment) are described in [docs/ROADMAP.md](docs/ROADMAP.md).
