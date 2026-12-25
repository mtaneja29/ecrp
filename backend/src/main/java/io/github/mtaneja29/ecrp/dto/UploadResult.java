package io.github.mtaneja29.ecrp.dto;

/** The answer to an upload. scoringError says why the scoring failed; null means it worked. */
public record UploadResult(UploadReceipt receipt, String scoringError) {
}
