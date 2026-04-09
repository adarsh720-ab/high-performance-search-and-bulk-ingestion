package com.optimization.service.impl;

import com.optimization.dto.BulkImportResult;
import com.optimization.exception.CsvImportException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ParameterizedPreparedStatementSetter;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.util.Collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BulkOrderImportServiceImplTest {

    private FakeJdbcTemplate jdbcTemplate;
    private BulkOrderImportServiceImpl service;

    @BeforeEach
    void setUp() {
        jdbcTemplate = new FakeJdbcTemplate();
        service = new BulkOrderImportServiceImpl(jdbcTemplate);
    }

    @Test
    void importCsv_insertsAllRows_whenCsvIsValid() {
        MultipartFile file = new MockMultipartFile(
                "file",
                "orders.csv",
                "text/csv",
                (
                        "lr_number,booking_date,consignor_name,consignee_name,origin,destination,vehicle_number,material_type,weight_kg,freight_charge,delivery_status\n" +
                                "1001,2026-04-01,ABC,XYZ,Mumbai,Pune,MH12AB1234,Steel,500,1234.5,PENDING\n" +
                                "1002,2026-04-02,AAA,BBB,Delhi,Jaipur,RJ14XY9999,Cement,600,2000.0,IN_TRANSIT\n"
                ).getBytes()
        );

        BulkImportResult result = service.importCsv(file);

        assertThat(jdbcTemplate.lastBatchSize).isEqualTo(1000);
        assertThat(jdbcTemplate.lastCollectionSize).isEqualTo(2);
        assertThat(result.getTotalRows()).isEqualTo(2);
        assertThat(result.getInsertedRows()).isEqualTo(2);
        assertThat(result.getSkippedRows()).isEqualTo(0);
        assertThat(result.getBatchSize()).isEqualTo(1000);
    }

    @Test
    void importCsv_throwsCsvImportException_whenLrNumberMissing() {
        MultipartFile file = new MockMultipartFile(
                "file",
                "orders.csv",
                "text/csv",
                (
                        "booking_date,origin,destination\n" +
                                "2026-04-01,Mumbai,Pune\n"
                ).getBytes()
        );

        assertThatThrownBy(() -> service.importCsv(file))
                .isInstanceOf(CsvImportException.class)
                .hasMessageContaining("Missing required lrNumber");
    }

    private static class FakeJdbcTemplate extends JdbcTemplate {
        private int lastBatchSize;
        private int lastCollectionSize;

        @Override
        public <T> int[][] batchUpdate(String sql,
                                       Collection<T> batchArgs,
                                       int batchSize,
                                       ParameterizedPreparedStatementSetter<T> pss) {
            this.lastBatchSize = batchSize;
            this.lastCollectionSize = batchArgs.size();

            int[] counts = batchArgs.stream().mapToInt(row -> 1).toArray();
            return new int[][]{counts};
        }
    }
}
