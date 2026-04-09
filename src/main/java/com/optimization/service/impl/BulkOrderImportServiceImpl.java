package com.optimization.service.impl;

import com.optimization.dto.BulkImportResult;
import com.optimization.dto.CreateOrderRequest;
import com.optimization.exception.CsvImportException;
import com.optimization.service.BulkOrderImportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ParameterizedPreparedStatementSetter;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class BulkOrderImportServiceImpl implements BulkOrderImportService {

    private static final int BATCH_SIZE = 1000;

    private static final String INSERT_SQL = """
            INSERT INTO lr_records (
                lr_number,
                booking_date,
                consignor_name,
                consignee_name,
                origin,
                destination,
                vehicle_number,
                material_type,
                weight_kg,
                freight_charge,
                delivery_status
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (lr_number) DO NOTHING
            """;

    private static final DateTimeFormatter[] SUPPORTED_DATE_FORMATS = new DateTimeFormatter[]{
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy")
    };

    private final JdbcTemplate jdbcTemplate;

    @Override
    public BulkImportResult importCsv(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new CsvImportException("CSV file is empty");
        }

        List<CreateOrderRequest> rows = parseCsv(file);
        if (rows.isEmpty()) {
            throw new CsvImportException("CSV has no data rows");
        }

        int[][] updateCounts = jdbcTemplate.batchUpdate(
                INSERT_SQL,
                rows,
                BATCH_SIZE,
                orderPreparedStatementSetter()
        );

        int insertedRows = Arrays.stream(updateCounts)
                .flatMapToInt(Arrays::stream)
                .map(this::toSuccessCount)
                .sum();

        int totalRows = rows.size();
        int skippedRows = totalRows - insertedRows;

        log.info("CSV import completed: totalRows={}, insertedRows={}, skippedRows={}", totalRows, insertedRows, skippedRows);

        return BulkImportResult.builder()
                .totalRows(totalRows)
                .insertedRows(insertedRows)
                .skippedRows(skippedRows)
                .batchSize(BATCH_SIZE)
                .build();
    }

    private ParameterizedPreparedStatementSetter<CreateOrderRequest> orderPreparedStatementSetter() {
        return (ps, order) -> {
            ps.setLong(1, order.getLrNumber());
            ps.setObject(2, order.getBookingDate());
            ps.setString(3, order.getConsignorName());
            ps.setString(4, order.getConsigneeName());
            ps.setString(5, order.getOrigin());
            ps.setString(6, order.getDestination());
            ps.setString(7, order.getVehicleNumber());
            ps.setString(8, order.getMaterialType());
            ps.setObject(9, order.getWeightKg());
            ps.setObject(10, order.getFreightCharge());
            ps.setString(11, order.getDeliveryStatus());
        };
    }

    private int toSuccessCount(int updateCount) {
        return (updateCount > 0 || updateCount == Statement.SUCCESS_NO_INFO) ? 1 : 0;
    }

    private List<CreateOrderRequest> parseCsv(MultipartFile file) {
        List<CreateOrderRequest> rows = new ArrayList<>();

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreHeaderCase(true)
                .setTrim(true)
                .build();

        try (Reader reader = new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8);
             CSVParser parser = format.parse(reader)) {

            for (CSVRecord record : parser) {
                rows.add(mapRecord(record));
            }

            return rows;
        } catch (IOException ex) {
            throw new CsvImportException("Failed to read CSV file", ex);
        }
    }

    private CreateOrderRequest mapRecord(CSVRecord record) {
        long rowNumber = record.getRecordNumber();

        Long lrNumber = parseLong(requiredValue(record, rowNumber, "lrNumber", "lr_number", "LR Number"), rowNumber, "lrNumber");
        LocalDate bookingDate = parseDate(optionalValue(record, "bookingDate", "booking_date", "Booking Date"), rowNumber, "bookingDate");
        Integer weightKg = parseInteger(optionalValue(record, "weightKg", "weight_kg", "Weight Kg"), rowNumber, "weightKg");
        Double freightCharge = parseDouble(optionalValue(record, "freightCharge", "freight_charge", "Freight Charge"), rowNumber, "freightCharge");

        return CreateOrderRequest.builder()
                .lrNumber(lrNumber)
                .bookingDate(bookingDate)
                .consignorName(optionalValue(record, "consignorName", "consignor_name", "Consignor Name"))
                .consigneeName(optionalValue(record, "consigneeName", "consignee_name", "Consignee Name"))
                .origin(optionalValue(record, "origin", "Origin"))
                .destination(optionalValue(record, "destination", "Destination"))
                .vehicleNumber(optionalValue(record, "vehicleNumber", "vehicle_number", "Vehicle Number"))
                .materialType(optionalValue(record, "materialType", "material_type", "Material Type"))
                .weightKg(weightKg)
                .freightCharge(freightCharge)
                .deliveryStatus(optionalValue(record, "deliveryStatus", "delivery_status", "Delivery Status"))
                .build();
    }

    private String requiredValue(CSVRecord record, long rowNumber, String... headers) {
        String value = optionalValue(record, headers);
        if (value == null) {
            throw new CsvImportException("Missing required lrNumber at CSV row " + rowNumber);
        }
        return value;
    }

    private String optionalValue(CSVRecord record, String... headers) {
        for (String header : headers) {
            if (record.isMapped(header)) {
                String value = record.get(header);
                if (value != null && !value.isBlank()) {
                    return value.trim();
                }
            }
        }
        return null;
    }

    private Long parseLong(String value, long rowNumber, String fieldName) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            throw new CsvImportException("Invalid " + fieldName + " at CSV row " + rowNumber + ": " + value);
        }
    }

    private Integer parseInteger(String value, long rowNumber, String fieldName) {
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            throw new CsvImportException("Invalid " + fieldName + " at CSV row " + rowNumber + ": " + value);
        }
    }

    private Double parseDouble(String value, long rowNumber, String fieldName) {
        if (value == null) {
            return null;
        }
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException ex) {
            throw new CsvImportException("Invalid " + fieldName + " at CSV row " + rowNumber + ": " + value);
        }
    }

    private LocalDate parseDate(String value, long rowNumber, String fieldName) {
        if (value == null) {
            return null;
        }

        for (DateTimeFormatter formatter : SUPPORTED_DATE_FORMATS) {
            try {
                return LocalDate.parse(value, formatter);
            } catch (DateTimeParseException ignored) {
                // Try next format
            }
        }

        throw new CsvImportException("Invalid " + fieldName + " at CSV row " + rowNumber + ": " + value);
    }
}

