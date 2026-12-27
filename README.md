# Engage Customer Retention Platform (ECRP)

[![Build and test](https://github.com/mtaneja29/ecrp/actions/workflows/build.yml/badge.svg)](https://github.com/mtaneja29/ecrp/actions/workflows/build.yml)

A churn prediction and retention platform for telecom companies. A company uploads its
customer data, a machine-learning model scores every customer's churn risk, and a dashboard
surfaces the at-risk list where an agent reviews each flagged customer and takes retention
action.

Built during an internship. Currently runs locally; a hosted demo is in progress.

![The Customers page: a chart of the monthly revenue at risk, and the list of customers most likely to leave](docs/customers-page.png)

## Architecture

Two services around one database:

```mermaid
flowchart LR
    Browser[React website<br/>in the browser] -->|REST /api| Spring
    Spring[Spring Boot :8080<br/>API, services, MySQL] -->|POST /predict-batch JSON| ML
    ML[FastAPI :8000<br/>scikit-learn model] --> Spring
    External[External systems] -->|REST /api + Swagger| Spring
```

- **Website (`frontend/`)** — React and TypeScript. It is built into plain files that Spring Boot
  serves, so the website and the API share one address and one login.
- **Spring Boot (`backend/`, :8080)** — owns customer data, the scoring workflow and the logins.
  Everything goes through a JSON REST API (`/api`) documented with Swagger.
- **FastAPI ML service (`ml-service/`, :8000)** — serves the scikit-learn churn model over
  HTTP with request validation and batch scoring.
- **MySQL** — stores uploaded customers and their prediction results.

The parts talk over HTTP/JSON, so each can be developed, retrained, or replaced independently.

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
├── frontend/            website (React, TypeScript, Vite)
├── database/            MySQL user + database setup script (not needed with Docker)
├── docs/
│   ├── API.md           REST API reference
│   ├── MODEL.md         detailed model documentation
│   └── ROADMAP.md       what is planned next
├── Dockerfile           image of the website and backend (the ML service has its own)
├── docker-compose.yml   runs everything together with MySQL
├── .env.example         template for the passwords Docker needs
└── README.md
```

## Tech stack

Java 21 · Spring Boot 4 · Spring Security · Spring Data JPA · MySQL · Flyway ·
springdoc-openapi (Swagger) · React · TypeScript · Vite · Python 3.12 · FastAPI · scikit-learn · pandas · Docker.

## Getting started

### Run it with Docker

The quickest way: it needs only [Docker](https://docs.docker.com/get-started/get-docker/), and brings its own MySQL.

1. Copy `.env.example` to `.env`, in the main folder of the repo:

   ```bash
   cp .env.example .env
   ```

2. Open `.env` and choose the passwords. The file explains each one, and it is gitignored.
3. Build and start everything. The first time takes a few minutes:

   ```bash
   docker compose up -d --build
   ```

Wait about half a minute for it to start, then open http://localhost:8080/ and [try it](#6-try-it).
`docker compose down` stops it and keeps the data.
If the site doesn't open, look at `docker compose ps` and `docker compose logs`.

The comment at the top of `docker-compose.yml` explains how to run it on a server.

### Run it without Docker

For working on the code. Run the commands of each step from the main folder of the repo, in a new terminal.

### Prerequisites

- Java 21 (e.g. Eclipse Temurin). Maven is not needed; the repo includes the Maven wrapper.
- Python 3.12+
- Node.js 24 (it builds the website)
- MySQL Server 8 (MySQL Workbench is handy for step 1)

### 1. Create the database

In MySQL Workbench, connect as `root`, open `database/churnpredictor-setup.sql`, replace
`pick_a_password` with a password of your choice, and run the whole script. It creates the
`churnpredictor` database and a user of the same name. Don't save the edited file, so your
password stays out of git.

The backend creates the tables itself when it first starts.

**Updating from an earlier version?** Keep your database and your `application.properties`; the
backend updates the tables and keeps your data. Only add the three `ecrp.*-password` lines from the
template to your `application.properties`, or nobody can log in. Build the website (step 4) and run
`./mvnw clean` once, which removes the old pages. Then restart both services and click *Re-run
predictions* once, so that every customer gets the reasons for their score.

### 2. Configure the backend

Copy the template and put the password from step 1 into `spring.datasource.password`:

```bash
cp backend/src/main/resources/application.properties.example backend/src/main/resources/application.properties
```

In the same file, choose passwords for the three logins (plain letters and digits). If you leave
one blank, that account doesn't exist. To change a password later, edit it here and restart.
The login page gives the demo password to every visitor, so it must differ from the other two; leave
it blank if you upload real customer data.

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

### 4. Build the website

```bash
cd frontend
npm install
npm run build
```

This puts the finished files into the backend. After a change to the website, repeat it and restart the
backend.

### 5. Start the backend (port 8080)

```bash
cd backend
./mvnw spring-boot:run        # Windows: mvnw.cmd spring-boot:run
```

Or open the `backend` folder in IntelliJ IDEA and run `EcrpApplication`.

### 6. Try it

Open http://localhost:8080/, log in as `admin` and go to *Upload*. Upload
`ml-service/dummy-customers.csv` (38 valid rows + 2 intentionally invalid, to show upload
validation) and the Customers page fills with scored customers. Log in as `agent`, or click *Try the
demo*, to see what the other roles can do.

### Working on the website

With the backend running, `npm run dev` in `frontend/` starts a second copy of the website at
http://localhost:5173 that shows every change to the code at once. It passes API calls on to port 8080.

### Troubleshooting

| Error | Cause |
|---|---|
| `release version 21 not supported` | The build is using an older JDK; point it at Java 21. |
| `Access denied for user 'churnpredictor'` | The password in `application.properties` doesn't match step 1. |
| `Communications link failure` | MySQL isn't running. |
| http://localhost:8080/ shows "Not Found" or the old pages | The website isn't built yet; do step 4 and restart the backend. |
| The login page refuses the right password | The account's password in `application.properties` is missing or blank, or the backend wasn't restarted after a change. |
| Scan fails with "the ML service is unreachable" | The ML service from step 3 isn't running. |

### Running the tests

```bash
(cd ml-service && pip install -r requirements-dev.txt && pytest)
(cd backend && ./mvnw verify)
(cd frontend && npm install && npm test)
```

The backend tests that need a real MySQL are skipped by default. To run them too, start a
throwaway MySQL on port 3307 (user `root`, no password) and set `ECRP_DB_TESTS=true`. They
delete data, so they only ever use that port and their own `ecrp_test` database.

GitHub Actions runs everything on every pull request and every push to `main`.

## Features

- Login with three roles (admin, agent, demo) for the website and the API. The log shows who
  uploaded, scanned, cleared or unflagged.
- Customers page: a chart of the monthly revenue at risk for every percent of churn risk, tabs for
  the risk bands, a search by customer ID, and pages of 20 customers, highest risk first.
- Customer page: churn risk, the model's own reasons for it, full profile, and the history of who
  unflagged the customer and when. An unflag can be undone.
- CSV upload with row-level validation and a receipt (received / loaded / skipped with
  reasons). A new upload replaces the current dataset, all or nothing: a file that can't be
  used changes nothing.
- Automatic churn scoring after upload via batch calls to the ML service.
- Re-running predictions keeps agents' decisions, and keeps the old scores if the ML service
  is down.
- Light and dark mode, a phone layout, and full keyboard support.

### Design notes

- **One question first.** The Customers page opens with one sentence and one chart that say where the
  money is at risk, and the list to work on is right below.
- **Orange means churn risk, and nothing else.** Buttons and links are black, white or grey, so
  the colour always carries the same information. Colour is never the only sign: each band also has
  a name and a small icon.
- **The address holds the state.** Tab, search and page are in the URL, so Back, reload and a shared
  link all show the same list.
- **Undo instead of "are you sure?".** Unflagging happens at once and offers an undo. Deleting all data
  can't be undone, so that does ask first.
- **Few dependencies.** React and React Router; the chart, the styles and the messages are written by hand.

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
