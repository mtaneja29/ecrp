# ECRP — REST API

The Spring Boot application exposes a JSON REST API alongside its web UI. This is the
machine-facing interface (external systems, scripts); the Thymeleaf pages are the
human-facing equivalent.

When the app is running, interactive documentation is available via Swagger UI at
**http://localhost:8080/swagger-ui/index.html**, and the raw OpenAPI spec at
`/v3/api-docs`. This document is the static reference.

- **Base URL:** `http://localhost:8080/api`
- **Login:** every endpoint needs one, see [Logging in](#logging-in).
- **Format:** JSON. `churnProbability` is a number from 0 to 1, so `0.865` means 86.5%.
- **Errors:** the endpoints below report problems in this shape; `detail` says what went wrong. A wrong
  path, method or content type gets Spring Boot's default error JSON instead:

```json
{ "title": "Not Found", "status": 404, "detail": "No customer with id 7", "instance": "/api/customers/7" }
```

- **Note:** scoring needs the ML service (FastAPI, :8000) to be running. Without it, `/upload`
  still loads the data, and the other endpoints work except `/scan`.

---

## Logging in

The API uses the same accounts and the same login as the web pages. In the browser, log in at
http://localhost:8080/login first, then open Swagger UI; "Try it out" works from there.

A script needs two cookies: `JSESSIONID` is the login, and `XSRF-TOKEN` holds a token that every
`POST` and `DELETE` must repeat in an `X-XSRF-TOKEN` header. The token proves that the request comes
from you and not from another website (CSRF protection). With curl, in Git Bash, macOS or Linux:

```bash
# 1. open the login page to get a token
curl -s -o /dev/null -c cookies.txt http://localhost:8080/login
TOKEN=$(awk '/XSRF-TOKEN/ {print $7}' cookies.txt)

# 2. log in (put in your password); a wrong password prints an address ending in /login?error
curl -s -o /dev/null -w '%{redirect_url}\n' -b cookies.txt -c cookies.txt -H "X-XSRF-TOKEN: $TOKEN" \
     --data-urlencode "username=agent" --data-urlencode "password=YOUR_PASSWORD" http://localhost:8080/login

# 3. the login changed the token, so read it again
TOKEN=$(awk '/XSRF-TOKEN/ {print $7}' cookies.txt)

# 4. use the API
curl -b cookies.txt "http://localhost:8080/api/customers?band=HIGH"
curl -b cookies.txt -H "X-XSRF-TOKEN: $TOKEN" -X POST http://localhost:8080/api/scan
```

`cookies.txt` holds your login, so delete it afterwards. A login ends after 30 minutes without a request.

Without a login the answer is `401` (`403` if a `POST` or `DELETE` also lacks the token). A role
that isn't allowed to do something, or a missing or old token, gives `403`; `detail` says which of
the two it is:

```json
{ "title": "Forbidden", "status": 403, "detail": "Your account is not allowed to do this.", "instance": "/api/scan" }
```

---

## Endpoints

| Method | Path | Purpose | Roles |
|---|---|---|---|
| POST | `/api/upload` | upload a customer CSV and score it | admin |
| GET | `/api/customers` | list scored customers by risk band, paginated | all |
| GET | `/api/customers/{id}` | get one customer with prediction and flag reasons | all |
| POST | `/api/scan` | re-run predictions for all customers | admin, agent |
| POST | `/api/customers/{id}/unflag` | mark a customer as handled | all |
| DELETE | `/api/customers` | delete all customers and predictions | admin |

"All" means admin, agent and demo. Any endpoint can also answer `401` or `403`, as described above.

---

### POST /api/upload

Uploads a customer CSV (multipart form field `file`), replaces the current dataset, and
scores every row. A file that can't be used is refused and the existing data stays as it was.
If the ML service is unreachable the data still loads and can be scored later via `/api/scan`.

- **Request:** `multipart/form-data`, field `file` = a `.csv` file
- **Response `200`:** upload receipt

```json
{
  "rowsReceived": 40,
  "rowsLoaded": 38,
  "rowsSkipped": 2,
  "sampleErrors": [
    "Row 8 (id 9518-RWHZL): blank TotalCharges",
    "Row 17 (id 1494-EJZDW): blank TotalCharges"
  ]
}
```

- **`400`** if no file is provided, a column is missing, the CSV is broken, or no row is valid.
- **`413`** if the file is too large.
- **`409`** if another upload, scan or clear is still running.

---

### GET /api/customers

Returns the summary counts and one page of scored customers, highest churn risk first.

- **Query params:**
  - `band` — `HIGH` | `MEDIUM` | `LOW` | `ALL` (default `HIGH`)
  - `page` — zero-based page number (default `0`, 20 per page); a page past the end returns the last one
- **Response `200`:**

```json
{
  "counts": {
    "totalCustomers": 7043,
    "all": { "total": 7043, "pending": 7043 },
    "high": { "total": 1409, "pending": 1409 },
    "medium": { "total": 2690, "pending": 2690 },
    "low": { "total": 2944, "pending": 2944 }
  },
  "band": "HIGH",
  "page": 0,
  "totalPages": 71,
  "rows": [
    {
      "customerId": 23335,
      "externalId": "9497-QCMMS",
      "contract": "Month-to-month",
      "tenure": 1,
      "monthlyCharges": 93.55,
      "churnProbability": 0.865,
      "riskBand": "HIGH",
      "actionStatus": "PENDING"
    }
  ]
}
```

(`totalCustomers` counts every uploaded customer; `all` counts only the scored ones. `pending` is how
many of them no agent has handled yet.)

- **`400`** if `band` is not one of the four values, or `page` is not a number.

---

### GET /api/customers/{id}

Returns one customer's full profile, prediction, and the reasons the model flagged them.

- **Path param:** `id` — the customer's internal id (from `customerId` in the list)
- **Response `200`:**

```json
{
  "customer": {
    "id": 23335,
    "externalId": "9497-QCMMS",
    "gender": "Male",
    "tenure": 1,
    "contract": "Month-to-month",
    "internetService": "Fiber optic",
    "monthlyCharges": 93.55,
    "totalCharges": 93.55
  },
  "prediction": {
    "churnProbability": 0.865,
    "riskBand": "HIGH",
    "assessedAt": "2026-08-06T18:59:00",
    "actionStatus": "PENDING"
  },
  "reasons": [
    "Month-to-month contract - no commitment; the contract type with the highest churn rate",
    "New customer (1 months) - churn risk is highest early in the relationship",
    "Fiber optic internet - historically the highest-churn service tier in this data"
  ]
}
```

(Abbreviated: the full customer object has all 19 feature fields, and this customer has more reasons.)

- **`404`** if the customer does not exist or has not been scored.

---

### POST /api/scan

Re-runs churn predictions for all loaded customers. Agents' decisions (`actionStatus`) are kept.

- **Request:** no body
- **Response `200`:**

```json
{ "scored": 7043 }
```

- **`503`** if the ML service is unreachable, **`502`** if it answers but the answer can't be used.
  Customers that were not reached keep their previous scores.
- **`409`** if another upload, scan or clear is still running.

---

### POST /api/customers/{id}/unflag

Marks a customer as handled (sets `actionStatus` to `UNFLAGGED`).

- **Path param:** `id`
- **Response `204`:** no content
- **`404`** if the customer does not exist or has not been scored.
- **`409`** if an upload is still replacing the data.

---

### DELETE /api/customers

Deletes all customer data and predictions.

- **Request:** no body
- **Response `204`:** no content
- **`409`** if another upload, scan or clear is still running.

---

## Status codes

| Code | Meaning |
|---|---|
| 200 | success, response body returned |
| 204 | success, no content |
| 400 | bad request (no file, a file that can't be used, or an invalid `band`, `page` or `id`) |
| 401 | not logged in |
| 403 | the role is not allowed to do this, or the CSRF token is missing or old |
| 404 | customer not found or not yet scored |
| 409 | another upload, scan or clear is still running |
| 413 | the uploaded file is too large |
| 500 | unexpected error; the details are in the server log |
| 502 | the ML service answered, but the answer can't be used |
| 503 | the ML service is unreachable |
