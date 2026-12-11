package id.payu.integration.camel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import id.payu.integration.adapter.camel.validator.OjkValidator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Characterization of OjkValidator (OJK regulatory report formats).
 *
 * <p>Gate loop 99 notes: null-map and wrong-type-value pins EXCLUDED (sole
 * producer OjkTransformer is type-safe; null argument outside contract per
 * loop94 policy). The lines.length &lt; 1 branch is dead (blank early-return +
 * split never yields zero length) — documented, not pinned.
 * DateTimeFormatter.ofPattern defaults to SMART resolution — probe-verified:
 * 2026-02-30 parses (adjusted), 2026-13-01 and 2026-1-5 fail.
 */
class OjkValidatorTest {

    private OjkValidator validator;

    @BeforeEach
    void setUp() {
        validator = new OjkValidator();
    }

    private static final String HEADER = "ReportDate,ReportType,InstitutionCode,Count,Amount,Currency";

    private static String row(String date, String count, String amount, String currency) {
        return date + ",DAILY,BANK," + count + "," + amount + "," + currency;
    }

    // ---------- validateCsv ----------

    @Test
    void csvNullOrBlankSingleEmptyError() {
        assertEquals(new OjkValidator.ValidationResult(false, List.of("CSV content is empty")),
                validator.validateCsv(null));
        assertEquals(List.of("CSV content is empty"), validator.validateCsv("   ").errors());
        assertEquals(List.of("CSV content is empty"), validator.validateCsv("").errors());
    }

    @Test
    void csvValidSingleRow() {
        String csv = HEADER + "\n" + row("2026-12-11", "5", "1250.75", "IDR");

        OjkValidator.ValidationResult result = validator.validateCsv(csv);

        assertTrue(result.valid());
        assertTrue(result.errors().isEmpty());
        assertFalse(result.hasErrors());
        assertEquals("", result.getErrorMessage());
    }

    @Test
    void csvHeaderMissingColumnsAndNoDataRowsAccumulateInOrder() {
        OjkValidator.ValidationResult result = validator.validateCsv("A,B,C");

        assertFalse(result.valid());
        assertEquals(List.of("CSV header missing required columns", "CSV has no data rows"),
                result.errors());
        assertEquals("CSV header missing required columns; CSV has no data rows",
                result.getErrorMessage());
    }

    @Test
    void csvHeaderSubstringsInAnyPositionAccepted() {
        String csv = "XInstitutionCodeY,ReportType,ReportDate,Count,Amount,Currency\n"
                + row("2026-12-11", "1", "1", "IDR");

        assertTrue(validator.validateCsv(csv).valid());
    }

    @Test
    void csvRowFieldErrorsExactMessagesAndLineNumbers() {
        String csv = HEADER + "\n" + row("11/12/2026", "abc", "xyz", "idr");

        assertEquals(List.of(
                "Line 2: Invalid date format: 11/12/2026",
                "Line 2: Invalid transaction count: abc",
                "Line 2: Invalid amount: xyz",
                "Line 2: Invalid currency code: idr"),
                validator.validateCsv(csv).errors());
    }

    @Test
    void csvInsufficientFieldsShortCircuitsRowChecks() {
        String csv = HEADER + "\n" + "not-a-date,only,three";

        assertEquals(List.of("Line 2: Insufficient fields (expected 6, got 3)"),
                validator.validateCsv(csv).errors());
    }

    @Test
    void csvBlankRowsSkippedAndLineNumbersCountThem() {
        String csv = HEADER + "\n\n" + row("2026-13-01", "1", "1", "USD");

        assertEquals(List.of("Line 3: Invalid date format: 2026-13-01"),
                validator.validateCsv(csv).errors());
    }

    @Test
    void csvFieldsOneAndTwoNeverValidatedExtraFieldsIgnored() {
        String csv = HEADER + "\n" + "2026-12-11,whatever,anything,7,10.5,EUR,EXTRA,MORE";

        assertTrue(validator.validateCsv(csv).valid());
    }

    @Test
    void csvSmartDateFeb30AcceptedMonth13Rejected() {
        String feb30 = HEADER + "\n" + row("2026-02-30", "1", "1", "IDR");
        assertTrue(validator.validateCsv(feb30).valid(), validator.validateCsv(feb30).errors().toString());

        String month13 = HEADER + "\n" + row("2026-13-01", "1", "1", "IDR");
        assertEquals(List.of("Line 2: Invalid date format: 2026-13-01"),
                validator.validateCsv(month13).errors());
    }

    @Test
    void csvCrlfLineEndingsAccepted() {
        String csv = HEADER + "\r\n" + row("2026-12-11", "5", "1250.75", "IDR") + "\r\n";

        assertTrue(validator.validateCsv(csv).valid(), validator.validateCsv(csv).errors().toString());
    }

    @Test
    void csvMultipleBadRowsAccumulateAllErrors() {
        String csv = HEADER + "\n" + row("bad", "x", "y", "ZZ") + "\n" + row("2026-12-11", "1", "1", "EURO");

        assertEquals(List.of(
                "Line 2: Invalid date format: bad",
                "Line 2: Invalid transaction count: x",
                "Line 2: Invalid amount: y",
                "Line 2: Invalid currency code: ZZ",
                "Line 3: Invalid currency code: EURO"),
                validator.validateCsv(csv).errors());
    }

    // ---------- validateXml ----------

    private static final String VALID_XML = """
            <?xml version="1.0" encoding="UTF-8"?>
            <OJKReport><Header><InstitutionCode>BANK</InstitutionCode><ReportType>DAILY</ReportType><ReportDate>2026-12-11</ReportDate></Header></OJKReport>
            """;

    @Test
    void xmlNullOrBlankSingleEmptyError() {
        assertEquals(List.of("XML content is empty"), validator.validateXml(null).errors());
        assertEquals(List.of("XML content is empty"), validator.validateXml("  ").errors());
    }

    @Test
    void xmlValidDocumentPasses() {
        OjkValidator.ValidationResult result = validator.validateXml(VALID_XML);

        assertTrue(result.valid(), result.errors().toString());
    }

    @Test
    void xmlMissingDeclarationOnly() {
        String xml = VALID_XML.substring(VALID_XML.indexOf("<OJKReport"));

        assertEquals(List.of("XML declaration missing"), validator.validateXml(xml).errors());
    }

    @Test
 void xmlMissingAllSectionsAccumulatesInFixedOrder() {
        OjkValidator.ValidationResult result = validator.validateXml("<root/>");

 // Six errors in fixed order; <root/> is well-formed so no parse error.
        assertEquals(List.of(
                "XML declaration missing",
                "Root element OJKReport missing",
                "Header section missing",
                "InstitutionCode element missing",
                "ReportType element missing",
                "ReportDate element missing"), result.errors());
    }

    @Test
    void xmlMalformedAppendsParseErrorWithPrefixOnly() {
        String xml = "<?xml version=\"1.0\"?><OJKReport><Header></OJKReport>";

        List<String> errors = validator.validateXml(xml).errors();

        assertTrue(errors.stream().anyMatch(e -> e.startsWith("XML is not well-formed: ")),
                errors.toString());
        assertTrue(errors.contains("InstitutionCode element missing"), errors.toString());
        assertFalse(errors.contains("Root element OJKReport missing"), errors.toString());
    }

 @Test
 void xmlRootCheckFiresOnceWhenEitherTagMissing() {
 // Closing tag present only inside a comment: contains() sees it, parser stays well-formed,
 // opening <OJKReport> absent -> single root error.
 String xml = "<?xml version=\"1.0\"?><Root><!-- </OJKReport> --><Header><InstitutionCode>B</InstitutionCode><ReportType>D</ReportType><ReportDate>2026-12-11</ReportDate></Header></Root>";

 assertEquals(List.of("Root element OJKReport missing"), validator.validateXml(xml).errors());
 // Both strings present (closing only inside a comment) -> no root error;
 // only the unclosed-root parse error remains.
 String commented = "<?xml version=\"1.0\"?><OJKReport><!-- </OJKReport> --><Header><InstitutionCode>B</InstitutionCode><ReportType>D</ReportType><ReportDate>2026-12-11</ReportDate></Header>";
 java.util.List<String> errors = validator.validateXml(commented).errors();
 assertEquals(1, errors.size(), errors.toString());
 assertTrue(errors.get(0).startsWith("XML is not well-formed: "), errors.toString());
 }

    // ---------- validateReportData ----------

    private static Map<String, Object> validData() {
        Map<String, Object> data = new HashMap<>();
        data.put("reportDate", "2026-12-11");
        data.put("reportType", "DAILY");
        data.put("institutionCode", "BANK");
        data.put("totalAmount", "1250.75");
        return data;
    }

    @Test
    void reportDataValidPasses() {
        assertTrue(validator.validateReportData(validData()).valid());
    }

    @Test
    void reportDataMissingFieldsRequiredInOrder() {
        OjkValidator.ValidationResult result = validator.validateReportData(new HashMap<>());

        assertEquals(List.of(
                "Report date is required",
                "Report type is required",
                "Institution code is required"), result.errors());
    }

    @Test
    void reportDataEmptyStringsRequiredButBlankTypeAndDateDiffer() {
        Map<String, Object> data = validData();
        data.put("reportDate", "");
        data.put("reportType", " ");
        data.put("institutionCode", "");
        // Blank reportType " " is NOT empty -> passes (isEmpty check, not isBlank).
        assertEquals(List.of("Report date is required", "Institution code is required"),
                validator.validateReportData(data).errors());
    }

    @Test
    void reportDataInvalidDateFormats() {
        Map<String, Object> data = validData();
        data.put("reportDate", "2026-13-01");
        assertEquals(List.of("Invalid report date format: 2026-13-01"),
                validator.validateReportData(data).errors());

        data.put("reportDate", "2026-1-5");
        assertEquals(List.of("Invalid report date format: 2026-1-5"),
                validator.validateReportData(data).errors());

        data.put("reportDate", " ");
        assertEquals(List.of("Invalid report date format:  "), // trailing space = the blank value
                validator.validateReportData(data).errors());
    }

    @Test
    void reportDataSmartDateFeb30Accepted() {
        Map<String, Object> data = validData();
        data.put("reportDate", "2026-02-30");

        assertTrue(validator.validateReportData(data).valid());
    }

    @Test
    void reportDataInstitutionCodePattern() {
        Map<String, Object> data = validData();
        data.put("institutionCode", "bank");
        assertEquals(List.of("Invalid institution code format: bank"),
                validator.validateReportData(data).errors());

        data.put("institutionCode", "BANKS");
        assertEquals(List.of("Invalid institution code format: BANKS"),
                validator.validateReportData(data).errors());

        data.put("institutionCode", "B1NK");
        assertEquals(List.of("Invalid institution code format: B1NK"),
                validator.validateReportData(data).errors());
    }

    @Test
    void reportDataTotalAmountVariants() {
        Map<String, Object> data = validData();
        data.put("totalAmount", "not-a-number");
        assertEquals(List.of("Invalid total amount: not-a-number"),
                validator.validateReportData(data).errors());

        data.put("totalAmount", 42);
        assertTrue(validator.validateReportData(data).valid(), "Integer via toString accepted");

        data.put("totalAmount", "1E+2");
        assertTrue(validator.validateReportData(data).valid(), "scientific notation accepted");

        data.remove("totalAmount");
        assertTrue(validator.validateReportData(data).valid(), "absent totalAmount skipped");

        data.put("totalAmount", null);
        assertTrue(validator.validateReportData(data).valid(), "null totalAmount skipped");
    }

    @Test
    void reportDataNullFieldValuesInHashMapTreatedAsRequired() {
        Map<String, Object> data = new HashMap<>();
        data.put("reportDate", null);
        data.put("reportType", null);
        data.put("institutionCode", null);

        assertEquals(List.of(
                "Report date is required",
                "Report type is required",
                "Institution code is required"), validator.validateReportData(data).errors());
    }

    // ---------- ValidationResult ----------

    @Test
    void validationResultHelpers() {
        OjkValidator.ValidationResult ok = new OjkValidator.ValidationResult(true, List.of());
        assertFalse(ok.hasErrors());
        assertEquals("", ok.getErrorMessage());

        OjkValidator.ValidationResult bad = new OjkValidator.ValidationResult(false, List.of("a", "b", "c"));
        assertTrue(bad.hasErrors());
        assertEquals("a; b; c", bad.getErrorMessage());
    }
}
