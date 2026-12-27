# The ML service: FastAPI with the trained model
FROM python:3.12-slim
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY app.py factors.py churn_model.joblib model_meta.json ./
# don't run as root
RUN useradd --system ecrp
USER ecrp
EXPOSE 8000
CMD ["uvicorn", "app:app", "--host", "0.0.0.0", "--port", "8000"]
