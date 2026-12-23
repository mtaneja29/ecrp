package io.github.mtaneja29.ecrp.service;

import static io.github.mtaneja29.ecrp.TestCsv.HEADER;
import static io.github.mtaneja29.ecrp.TestCsv.file;
import static io.github.mtaneja29.ecrp.TestCsv.row;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.mtaneja29.ecrp.dao.CustomerRepository;
import io.github.mtaneja29.ecrp.dto.UploadReceipt;

import jakarta.persistence.EntityManager;

/** Which files and rows are accepted. No Spring and no database: everything around the service is a mock. */
class UploadServiceImplTest {

    private final DataLock dataLock = new DataLock();
    private final UploadServiceImpl uploadService = new UploadServiceImpl(
            mock(CustomerRepository.class), mock(EntityManager.class),
            new TransactionTemplate(mock(PlatformTransactionManager.class)), dataLock);

    @ParameterizedTest
    @ValueSource(strings = {
            "",                                                      // empty file
            "name,age\nAsha,30\n",                                   // some other file
            "tenure," + HEADER,                                      // the same column twice
            HEADER,                                                  // no rows at all
            HEADER + "A1,Female\n",                                  // no valid row
            HEADER + "A1,\"never closed\n"})                         // broken CSV
    void unusableFileIsRefused(String text) {
        assertThatThrownBy(() -> uploadService.load(file(text)))
                .isInstanceOf(IllegalArgumentException.class);

        // the lock was given back, so the next upload works
        assertThat(uploadService.load(file(HEADER + row("A1", "5", "149.25"))).rowsLoaded()).isEqualTo(1);
    }

    @Test
    void brokenCsvMessageSaysWhereToLook() {
        String text = HEADER + row("A1", "5", "149.25") + "A2,\"never closed\n";

        assertThatThrownBy(() -> uploadService.load(file(text)))
                .hasMessage("the CSV is broken near row 2 - check for a quote mark that is never closed");
    }

    @Test
    void fileSavedFromExcelIsAccepted() {
        UploadReceipt receipt = uploadService.load(file("\uFEFF" + HEADER + row("A1", "5", "149.25")));

        assertThat(receipt.rowsLoaded()).isEqualTo(1);
    }

    @Test
    void blankTotalChargesIsFineOnlyForBrandNewCustomers() {
        UploadReceipt receipt = uploadService.load(file(HEADER + row("NEW", "0", "") + row("OLD", "5", "")));

        assertThat(receipt.rowsLoaded()).isEqualTo(1);
        assertThat(receipt.sampleErrors()).singleElement().asString()
                .contains("OLD", "blank TotalCharges");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "ID-LONGER-THAN-THE-32-CHAR-COLUMN,Female,0,Yes,No,5,Yes,No,DSL,No,Yes,No,No,No,No,Month-to-month,Yes,Electronic check,29.85,149.25",
            "A2,Female,0,Yes,No,5,Yes,No,DSL,No,Yes,No,No,No,No,Month-to-month,Yes,Electronic check,29.85,NaN",
            "A2,Female,0,Yes,No,5,Yes,No,DSL,No,Yes,No,No,No,No,Month-to-month,Yes,Electronic check,29.85,1,234.50",
            "A2,Female",
            "A1,Female,0,Yes,No,5,Yes,No,DSL,No,Yes,No,No,No,No,Month-to-month,Yes,Electronic check,29.85,149.25"})
    void badRowIsSkippedAndTheRestStillLoads(String badRow) {
        UploadReceipt receipt = uploadService.load(file(HEADER + row("A1", "5", "149.25") + badRow + "\n"));

        assertThat(receipt.rowsLoaded()).isEqualTo(1);
        assertThat(receipt.rowsSkipped()).isEqualTo(1);
        assertThat(receipt.sampleErrors()).hasSize(1);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void uploadIsLoggedWithoutCustomerData(CapturedOutput output) {
        uploadService.load(file(HEADER + row("GOOD-ID", "5", "149.25") + row("BAD-ID", "5", "")));

        // the receipt quotes the ids of bad rows, so logging the whole receipt would leak them
        assertThat(output).contains("2 rows received, 1 loaded, 1 skipped").doesNotContain("GOOD-ID", "BAD-ID");
    }
}
