import pandas as pd

# The columns behind each reason an agent sees. Columns that overlap are added up into one
# factor, because their single coefficients are not reliable (docs/MODEL.md section 9).
FACTORS = {
    "tenure": ["tenure"],
    "contract": ["Contract"],
    "payment": ["PaymentMethod"],
    "billing": ["PaperlessBilling"],
    "household": ["SeniorCitizen", "Partner", "Dependents"],
    "services": ["MonthlyCharges", "PhoneService", "MultipleLines", "InternetService",
                 "OnlineSecurity", "OnlineBackup", "DeviceProtection", "TechSupport",
                 "StreamingTV", "StreamingMovies"],
}


# train.py uses this for the averages and app.py for each customer, so both add up the same way
def factor_parts(model, customers):
    # the model's score is a sum of coefficient x input: keep the single parts of that sum
    parts = model["prep"].transform(customers) * model["clf"].coef_[0]
    # input names look like "num__tenure" or "cat__Contract_One year": keep the column name only
    columns = [name.split("__")[1].split("_")[0]
               for name in model["prep"].get_feature_names_out()]
    parts = pd.DataFrame(parts, columns=columns)
    # one row per customer, one column per factor
    return pd.DataFrame({factor: parts[members].sum(axis=1)
                         for factor, members in FACTORS.items()})
