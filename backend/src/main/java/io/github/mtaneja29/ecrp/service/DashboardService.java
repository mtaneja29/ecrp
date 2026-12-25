package io.github.mtaneja29.ecrp.service;

import io.github.mtaneja29.ecrp.dto.BandFilter;
import io.github.mtaneja29.ecrp.dto.CustomerReview;
import io.github.mtaneja29.ecrp.dto.DashboardView;

public interface DashboardService {

    /** A page number that is too low or too high gives the first or the last page. */
    DashboardView getDashboard(BandFilter band, int page);

    /** @throws CustomerNotFoundException if the customer does not exist or has not been scored */
    CustomerReview getReview(Long customerId);

    /**
     * Marks a customer as handled and remembers who did it. Doing it again changes nothing.
     *
     * @throws CustomerNotFoundException if the customer does not exist or has not been scored
     * @throws DataBusyException if an upload is still replacing the data
     */
    void unflag(Long customerId);

    /**
     * Deletes all customers with their predictions and history.
     *
     * @throws DataBusyException if an upload, scan or clear is already running
     */
    void clearAll();
}
