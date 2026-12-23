package io.github.mtaneja29.ecrp.dto;

import io.github.mtaneja29.ecrp.entity.Customer;

/** A customer's profile. Separate from the entity, so a new database column never appears in the API by accident. */
public record CustomerDetails(
        Long id,
        String externalId,
        String gender,
        Integer seniorCitizen,
        String partner,
        String dependents,
        Integer tenure,
        String phoneService,
        String multipleLines,
        String internetService,
        String onlineSecurity,
        String onlineBackup,
        String deviceProtection,
        String techSupport,
        String streamingTv,
        String streamingMovies,
        String contract,
        String paperlessBilling,
        String paymentMethod,
        Double monthlyCharges,
        Double totalCharges) {

    // keep the order of the fields above: most are Strings, so the compiler can't notice a swap
    public static CustomerDetails from(Customer customer) {
        return new CustomerDetails(
                customer.getId(),
                customer.getExternalId(),
                customer.getGender(),
                customer.getSeniorCitizen(),
                customer.getPartner(),
                customer.getDependents(),
                customer.getTenure(),
                customer.getPhoneService(),
                customer.getMultipleLines(),
                customer.getInternetService(),
                customer.getOnlineSecurity(),
                customer.getOnlineBackup(),
                customer.getDeviceProtection(),
                customer.getTechSupport(),
                customer.getStreamingTv(),
                customer.getStreamingMovies(),
                customer.getContract(),
                customer.getPaperlessBilling(),
                customer.getPaymentMethod(),
                customer.getMonthlyCharges(),
                customer.getTotalCharges());
    }
}
