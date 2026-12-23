package io.github.mtaneja29.ecrp.service;

public interface ScanService {

    /**
     * Scores every customer in the database via the ML service and updates their
     * predictions. Agents' decisions are kept. If the ML service fails part-way,
     * customers it did not reach keep their previous scores.
     *
     * @return number of customers scored
     * @throws MlServiceException if the ML service is unreachable or its answer can't be used
     * @throws DataBusyException if an upload, scan or clear is already running
     */
    int scanAll();
}
