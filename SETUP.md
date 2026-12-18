# New-machine setup (instructions for Claude Code)

> **For the user:** after cloning, open Claude Code in the repo folder and say:
> *"Follow SETUP.md and get ECRP running."*

---

## For Claude Code: read this first

You are setting up ECRP (Engage Customer Retention Platform) on a fresh Windows laptop for
the repo owner. Work through the steps **in order**, one at a time. After each step, say
what you did and what you found, then continue. Stop and ask when a step says **ASK**.

### Who you're working with
- A beginner Java/Spring developer (Chad Darby's *Spring Boot 4, Spring 7 & Hibernate for
  Beginners* course: sections 1-4, 6, 7 done; no Spring Security yet). New to Python and ML.
- Explain the *why* before doing things. Map Python/ML ideas to Spring analogies.
- Before writing any non-trivial code, give a layout/plan and **wait for approval**.
- When asked to go step by step, pause between steps and wait for "go".
- Keep solutions minimal. Don't burn tokens on long detours.
- **Commits:** never add yourself as co-author. No `Co-Authored-By` lines, ever.
- **Never commit** `springpoc/src/main/resources/application.properties` (holds the real
  DB password; it's gitignored). `application.properties.example` is the committed template.

### What the project is
- `ml-service/`: FastAPI + scikit-learn model (`churn_model.joblib` is committed; no
  retraining needed). Port **8000**. Must be started **from inside `ml-service/`**.
- `springpoc/`: Spring Boot 4 MVC app (Java **21**, Maven, Thymeleaf, JPA, MySQL). Port
  **8080**. Calls the ML service over HTTP. Package `com.example.churnpoc` (the "poc" names
  are deliberate; don't rename).
- `database/churnpredictor-setup.sql`: creates MySQL user + database + tables.
- `docs/`: MODEL.md (model details), API.md, ROADMAP.md.

---

## Step 1: Check prerequisites

Run these and report which are missing or the wrong version:

```powershell
git --version
java -version          # need 21+
python --version       # need 3.12+
mysql --version        # MySQL Server 8 (may not be on PATH; check "C:\Program Files\MySQL")
mvn -version           # optional; the user normally runs Spring from IntelliJ
```

Also check that IntelliJ IDEA and MySQL Workbench are installed (look in Start-menu
folders / `C:\Program Files`).

**ASK** before installing anything. Suggested winget IDs:

| Tool | winget ID |
|---|---|
| JDK 21 | `EclipseAdoptium.Temurin.21.JDK` |
| Python 3.12 | `Python.Python.3.12` |
| MySQL Server + Workbench | `Oracle.MySQL` (the MySQL Installer; the user sets the root password themselves) |
| IntelliJ Community | `JetBrains.IntelliJIDEA.Community` |

After installs, the terminal may need restarting for PATH changes.

## Step 2: Git identity

```powershell
git config --global user.name
git config --global user.email
```

If `user.name` is empty, set it to `Mrigaj`. If `user.email` is empty, **ASK** the user
for it. Don't guess.

## Step 3: Python dependencies

```powershell
cd ml-service
pip install -r requirements.txt
```

## Step 4: Database (the user does the password part)

The user runs the setup script themselves, because it needs the MySQL **root** password and
sets a new password. Tell them:

1. Open MySQL Workbench → root connection.
2. File → Open SQL Script → `database/churnpredictor-setup.sql`.
3. Replace `pick_a_password` with a password of their choice.
4. Click the lightning bolt to run it all. **Don't save** the edited file (keeps the
   password out of git).

Wait for them to confirm it ran without errors.

## Step 5: Spring config

```powershell
Copy-Item springpoc/src/main/resources/application.properties.example springpoc/src/main/resources/application.properties
```

Then tell the user to open the new `application.properties` and replace `CHANGE_ME` with
the password from Step 4. Don't type the password yourself, and confirm `git status`
does not list this file (it should be ignored).

## Step 6: Start the ML service

From `ml-service/` (start it in the background so you can keep working):

```powershell
cd ml-service
uvicorn app:app --port 8000
```

Verify: `curl http://localhost:8000/health` should return OK JSON.

## Step 7: Start the Spring app

Preferred: tell the user to open the `springpoc` folder in IntelliJ, set the project SDK to
JDK 21 (File → Project Structure), and run `ChurnPocApplication`. If `mvn` is on PATH you can
instead run it yourself in the background:

```powershell
cd springpoc
mvn spring-boot:run
```

Common failures:
- `release version 21 not supported`: the build is using an older JDK; point it at JDK 21.
- `Access denied for user 'churnpredictor'`: the password in `application.properties`
  doesn't match Step 4.
- `Communications link failure`: the MySQL service isn't running (check Windows Services).

## Step 8: Smoke test

1. Open http://localhost:8080 → it should redirect to the Upload page (DB is empty).
2. Upload `ml-service/dummy-customers.csv` → the dashboard should fill with HIGH/MEDIUM/LOW
   risk customers.
3. Swagger UI: http://localhost:8080/swagger-ui.html (Spring) and
   http://localhost:8000/docs (FastAPI).

If all three work, setup is done. Tell the user, and mention where things stand (below).

---

## Where the project stands (as of 2026-12-18)

- **`main`**: working app (upload → scan → dashboard → customer review/unflag), scaled for
  large CSVs, Swagger, rebranded to ECRP, Java 21.
- **`ml-model-improvements`** branch (pushed, **not merged**): fixes new customers with
  blank `TotalCharges` being rejected; calibrated probabilities (no `class_weight`);
  5-fold cross-validated model selection. Waiting on the user to decide whether to merge.
- **Next planned work: deployment.** Docker (Dockerfiles for both services + docker-compose
  with MySQL), then Kubernetes. Plan was discussed but **not started**; the user wants to
  review and approve before any code. The first step will be making
  `churn.api.base-url` and the DB credentials environment-variable driven. Hosting not
  chosen yet (AWS EC2 t3.small via free credits, Oracle Always Free, DigitalOcean via the
  GitHub Student Pack, or Azure for Students).
