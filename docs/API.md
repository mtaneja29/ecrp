# ECRP — REST API

The Spring Boot application has one JSON REST API. The website uses it for everything it shows
and does, and so can scripts and other systems.

When the app is running, interactive documentation is available via Swagger UI at
**http://localhost:8080/swagger-ui/index.html**, and the raw OpenAPI spec at
`/v3/api-docs`. This document is the static reference.

- **Base URL:** `http://localhost:8080/api`
- **Login:** every endpoint except login, logout and `/demo` needs one, see [Logging in](#logging-in).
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

The accounts are the same as on the website. To use Swagger UI, log in at http://localhost:8080/login
first (without a login it sends you there); "Try it out" works from then on.

A login is kept in two cookies: `JSESSIONID` is the login itself, and `XSRF-TOKEN` holds a token that
every `POST` and `DELETE`, the login too, must repeat in an `X-XSRF-TOKEN` header. The token proves that
the request comes from you and not from another website (CSRF protection).

1. `GET /api/me` answers `401` while nobody is logged in, but it already sets the `XSRF-TOKEN` cookie.
2. `POST /api/login` with that token logs in.
3. The login changed the token, so read the cookie again before the next `POST` or `DELETE`.
4. `POST /api/logout` logs out and deletes the token. To log in again, start at step 1.

With curl, in Git Bash, macOS or Linux:

```bash
# 1. get a token
curl -s -o /dev/null -c cookies.txt http://localhost:8080/api/me
TOKEN=$(awk '/XSRF-TOKEN/ {print $7}' cookies.txt)

# 2. log in (put in your password); prints 204, or 401 if the password is wrong
curl -s -o /dev/null -w '%{http_code}\n' -b cookies.txt -c cookies.txt -H "X-XSRF-TOKEN: $TOKEN" \
     --data-urlencode "username=agent" --data-urlencode "password=YOUR_PASSWORD" http://localhost:8080/api/login

# 3. read the new token
TOKEN=$(awk '/XSRF-TOKEN/ {print $7}' cookies.txt)

# 4. use the API
curl -b cookies.txt http://localhost:8080/api/me
curl -b cookies.txt "http://localhost:8080/api/customers?band=HIGH"
curl -b cookies.txt -H "X-XSRF-TOKEN: $TOKEN" -X POST http://localhost:8080/api/scan

# 5. log out
curl -b cookies.txt -H "X-XSRF-TOKEN: $TOKEN" -X POST http://localhost:8080/api/logout
```

`cookies.txt` holds your login, so delete it afterwards. Without a logout, a login ends after 30 minutes without a request.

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
| POST | `/api/login` | log in | no login needed |
| POST | `/api/logout` | log out | no login needed |
| GET | `/api/demo` | the login of the demo account | no login needed |
| GET | `/api/me` | who is logged in, and with which role | all |
| POST | `/api/upload` | upload a customer CSV and score it | admin |
| GET | `/api/customers` | list scored customers by risk band, paginated | all |
| GET | `/api/chart` | monthly revenue at risk for every percent of churn risk | all |
| GET | `/api/customers/{id}` | get one customer with prediction, reasons and history | all |
| POST | `/api/scan` | re-run predictions for all customers | admin, agent |
| POST | `/api/customers/{id}/unflag` | mark a customer as handled | all |
| POST | `/api/customers/{id}/undo-unflag` | undo an unflag | all |
| DELETE | `/api/customers` | delete all customers, predictions and history | admin |

"All" means admin, agent and demo. Every endpoint that needs a login can also answer `401` or `403`,
as described above.

---

### POST /api/login

- **Request:** form fields `username` and `password` (`application/x-www-form-urlencoded`)
- **Response `204`:** logged in, no content; `GET /api/me` tells who it is
- **`401`** if the username or password is wrong (the answer doesn't say which).
- **`403`** if the CSRF token is missing or old.

---

### POST /api/logout

- **Request:** no body
- **Response `204`:** logged out, no content; the same if nobody was logged in
- **`403`** if the CSRF token is missing or old.

---

### GET /api/demo

The username and password of the demo account, for the login page's "Try the demo" button. They are
public on purpose; the button then logs in with `POST /api/login` like anybody else.

- **Response `200`:**

```json
{ "username": "demo", "password": "THE_DEMO_PASSWORD" }
```

- **Response `204`:** there is no demo account (`ecrp.demo-password` is blank), no content

---

### GET /api/me

- **Response `200`:** `role` is `ADMIN`, `AGENT` or `DEMO`

```json
{ "username": "agent", "role": "AGENT" }
```

- **`401`** if nobody is logged in.

---

### POST /api/upload

Uploads a customer CSV (multipart form field `file`), replaces the current dataset, and
scores every row. A file that can't be used is refused and the existing data stays as it was.
If only the scoring fails, the data stays loaded and can be scored later via `/api/scan`.

- **Request:** `multipart/form-data`, field `file` = a `.csv` file
- **Response `200`:** the receipt, and why the scoring failed (`null` if it worked)

```json
{
  "receipt": {
    "rowsReceived": 40,
    "rowsLoaded": 38,
    "rowsSkipped": 2,
    "sampleErrors": [
      "Row 8 (id 9518-RWHZL): blank TotalCharges",
      "Row 17 (id 1494-EJZDW): blank TotalCharges"
    ]
  },
  "scoringError": null
}
```

With the ML service stopped, `scoringError` is `"the ML service is unreachable - is it running?"`.

- **`400`** if no file is provided, a column is missing, the CSV is broken, or no row is valid.
- **`413`** if the file is too large.
- **`409`** if another upload, scan or clear is still running.

---

### GET /api/customers

Returns the summary counts and one page of scored customers, highest churn risk first.

- **Query params:**
  - `band` — `HIGH` | `MEDIUM` | `LOW` | `ALL` (default `HIGH`)
  - `search` — keeps the customers whose `externalId` contains this text (default: everyone); capital and
    small letters count as the same
  - `page` — zero-based page number (default `0`, 20 per page); a page past the end returns the last one
- **Response `200`:**

```json
{
  "counts": {
    "totalCustomers": 7043,
    "all": { "total": 7043, "pending": 7043, "revenueAtRisk": 139178.32 },
    "high": { "total": 1409, "pending": 1409, "revenueAtRisk": 77338.09 },
    "medium": { "total": 2690, "pending": 2690, "revenueAtRisk": 53579.65 },
    "low": { "total": 2944, "pending": 2944, "revenueAtRisk": 8260.58 }
  },
  "band": "HIGH",
  "page": 0,
  "totalPages": 71,
  "totalRows": 1409,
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

(`totalRows` is how many customers are on all pages together. The `counts` are always about everyone,
whatever `band` and `search` say. `totalCustomers` counts every uploaded customer; `all` counts only the scored ones. `pending` is how
many of them no agent has handled yet. `revenueAtRisk` is how much of their monthly
bills we can expect to lose: the sum of `monthlyCharges` x `churnProbability` over the pending customers.)

- **`400`** if `band` is not one of the four values, or `page` is not a number.

---

### GET /api/chart

The pending customers for every percent of churn risk, lowest first. A percent without any is left out.

- **Response `200`:**

```json
[
  { "percent": 52, "pending": 49, "revenueAtRisk": 1827.61 },
  { "percent": 53, "pending": 49, "revenueAtRisk": 2079.18 }
]
```

(`percent` is rounded down: 53 means 53% up to 54%. 99 includes 100%.)

---

### GET /api/customers/{id}

Returns one customer's full profile, the prediction with its reasons, and what was done about it.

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
    "assessedAt": "2026-08-06T13:29:00Z",
    "actionStatus": "UNFLAGGED"
  },
  "reasons": [
    "Services and bill: fiber optic internet, 93.55 a month",
    "Newer customer than average: 1 month",
    "Month-to-month contract"
  ],
  "history": [
    { "action": "UNFLAGGED", "username": "agent", "createdAt": "2026-08-07T04:52:40Z" },
    { "action": "PENDING", "username": "agent", "createdAt": "2026-08-07T04:45:31Z" },
    { "action": "UNFLAGGED", "username": "demo", "createdAt": "2026-08-07T04:45:12Z" }
  ]
}
```

(Abbreviated: the full customer object has all 19 feature fields.)

- `reasons` come from the model: up to three things that push this customer's risk above the average,
  the strongest first. If nothing stands out, or the customer was scored before reasons were saved, there
  is one line that says so.
- `history` lists who changed the `actionStatus` and when, the newest first. `action` is the new status:
  `UNFLAGGED` for an unflag, `PENDING` for an undo. Changes made before the history was added are not in it.
- Times are in UTC (the `Z` at the end).
- **`404`** if the customer does not exist or has not been scored.

---

### POST /api/scan

Re-runs churn predictions for all loaded customers. Agents' decisions (`actionStatus`) and the history are kept.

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

Marks a customer as handled (sets `actionStatus` to `UNFLAGGED`) and adds a line to their history.
Doing it twice is fine: the answer is the same, and the history gets only one line.

- **Path param:** `id`
- **Response `204`:** no content
- **`404`** if the customer does not exist or has not been scored.
- **`409`** if an upload is still replacing the data.

---

### POST /api/customers/{id}/undo-unflag

Undoes an unflag (sets `actionStatus` back to `PENDING`) and adds a line to the customer's history; the
line of the unflag stays. Doing it twice, or for a customer who is already `PENDING`, changes nothing
and gives the same answer.

- **Path param:** `id`
- **Response `204`:** no content
- **`404`** if the customer does not exist or has not been scored.
- **`409`** if an upload is still replacing the data.

---

### DELETE /api/customers

Deletes all customer data, predictions and history.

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
| 401 | not logged in, or a wrong username or password |
| 403 | the role is not allowed to do this, or the CSRF token is missing or old |
| 404 | customer not found or not yet scored |
| 409 | another upload, scan or clear is still running |
| 413 | the uploaded file is too large |
| 500 | unexpected error; the details are in the server log |
| 502 | the ML service answered, but the answer can't be used |
| 503 | the ML service is unreachable |
