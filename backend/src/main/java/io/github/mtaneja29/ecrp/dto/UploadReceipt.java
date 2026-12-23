package io.github.mtaneja29.ecrp.dto;

import java.util.List;

/** What happened to an uploaded file: how many rows were loaded, and why the first few others were not. */
public record UploadReceipt(
        int rowsReceived,
        int rowsLoaded,
        int rowsSkipped,
        List<String> sampleErrors) {
}
