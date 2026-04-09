package com.optimization.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * PostgreSQL source-of-truth entity.
 *
 * FIX: lrNumber is a BIGINT PK. We never use @GeneratedValue here because
 * LR numbers are business-assigned (provided by the caller), not DB-generated.
 * If you use @GeneratedValue with IDENTITY strategy on a caller-supplied ID,
 * Hibernate may skip the INSERT entirely on merge — causing your "record count
 * does not increase" bug.
 *
 * FIX: Added @Column(nullable = false, unique = true) to lrNumber so the DB
 * enforces uniqueness and gives a clear constraint violation on duplicates.
 */
@Entity
@Table(
    name = "lr_records",
    indexes = {
        // Explicit DB index on PK (redundant but documents intent; PK auto-creates index)
        @Index(name = "idx_lr_number", columnList = "lr_number")
    }
)
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class OrderEntity {

    @Id
    @Column(name = "lr_number", nullable = false, unique = true)
    private Long lrNumber;

    @Column(name = "booking_date")
    private LocalDate bookingDate;

    @Column(name = "consignor_name", length = 100)
    private String consignorName;

    @Column(name = "consignee_name", length = 100)
    private String consigneeName;

    @Column(name = "origin", length = 100)
    private String origin;

    @Column(name = "destination", length = 100)
    private String destination;

    @Column(name = "vehicle_number", length = 20)
    private String vehicleNumber;

    @Column(name = "material_type", length = 100)
    private String materialType;

    @Column(name = "weight_kg")
    private Integer weightKg;

    @Column(name = "freight_charge")
    private Double freightCharge;

    @Column(name = "delivery_status", length = 30)
    private String deliveryStatus;
}
