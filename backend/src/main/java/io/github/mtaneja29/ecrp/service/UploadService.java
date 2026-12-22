package io.github.mtaneja29.ecrp.service;

import org.springframework.web.multipart.MultipartFile;

import io.github.mtaneja29.ecrp.dto.UploadReceipt;

public interface UploadService {

    /**
     * Replaces all customers with the rows of a CSV file. All or nothing: if this throws,
     * the existing data has not been changed.
     *
     * @throws IllegalArgumentException if the file can't be used
     * @throws DataBusyException if an upload, scan or clear is already running
     */
    UploadReceipt load(MultipartFile theFile);
}
