package io.github.mtaneja29.ecrp.service;

import io.github.mtaneja29.ecrp.dto.CustomerReview;
import io.github.mtaneja29.ecrp.dto.DashboardView;

public interface DashboardService {

    DashboardView getDashboard(String band, int page);

    CustomerReview getReview(Long customerId);

    void unflag(Long customerId);

    void clearAll();
}
