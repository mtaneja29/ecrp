# ECRP — Roadmap

What is planned next. Nothing in the numbered sections is built yet, unless a point says otherwise.

**Current state:** a company can upload customer data, the model scores every customer's
churn risk and gives the reasons for it, and an agent works the at-risk list on the website
(review, unflag, undo). The website and the API need a login, with three roles (admin, agent, demo).
Everything runs with one Docker command, and automatic tests check every pull request.

---

## 1. Retention workflow (LLM-assisted)

The core missing half of the product: acting on the predictions, not just surfacing them.

- **LLM-drafted retention messages** — for a HIGH-risk customer, an LLM drafts a
  personalized retention offer/message based on the customer's profile and churn reasons.
- **Human-in-the-loop approval** — the drafted message is stored as pending; an agent
  reviews, edits, approves, or rejects it before anything is sent. No message goes out
  without human sign-off.
- **Retention offers & campaigns** — `RetentionOffer` and `Campaign` entities with CRUD, so
  actions are tracked and grouped rather than one-off.

## 2. Model improvements

- **Retrain on real outcomes** — replace the static Kaggle-trained model with one retrained
  periodically on the company's own accumulated churn outcomes.
- **Model versioning** — keep previous model artifacts and record which model version scored
  each customer, so results are reproducible and comparisons are possible.
- **Tunable risk thresholds** — the LOW/MEDIUM/HIGH band cut-points now come from
  `model_meta.json` (half / double the average churn rate); tune them against the business
  cost of an offer vs. a lost customer.
- **Richer models** — re-evaluate gradient boosting and other models as the dataset grows,
  measured on the same held-out test split as the current model.

## 3. Data & scoring

- **Scheduled batch scoring** — a background job that re-scores all customers on a schedule,
  rather than only on upload.
- **Prediction history** — persist each scoring run so a customer's risk trend over time is
  visible, not just their latest score.
- **Incremental uploads** — support merging/updating customers by ID, instead of the current
  replace-everything semantics, so agents' decisions also survive a new upload.
- **Re-open on higher risk** — bring an unflagged customer back to the list when a rescan moves
  them to a higher risk band (currently the agent's decision always stays).

## 4. Security & hardening

- **Safer public login** — HTTPS with secure cookies, and a limit on failed logins, before the
  hosted demo opens. The login itself is built.
- **Environment configuration** — separate dev/prod configuration and secrets management.

## 5. Cloud deployment

The Docker images are ready; where they will run is not decided yet.

- **Cloud hosting** — run the images on a cloud server, with HTTPS and a domain name. A managed
  MySQL service (e.g. Amazon RDS) could later replace the database container.
- **Automatic deployment** — put a new version online once its tests have passed.
- **Managed retraining** — a repeatable way to retrain the model and put the new version online.
