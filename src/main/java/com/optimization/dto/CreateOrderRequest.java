package com.optimization.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * ─── WHY A SEPARATE DTO? ───────────────────────────────────────────────────
 * Receiving the JPA entity (@Entity) directly in @RequestBody has serious problems:
 *  1. If a client doesn't send lrNumber, Hibernate sees id=null and may throw
 *     "ids for this class must be manually assigned before calling save()"
 *     — this is one root cause of your "record count does not increase" bug.
 *  2. Exposing entity internals directly couples your API to your DB schema.
 *  3. @Valid constraints on the entity don't always fire correctly on @RequestBody.
 *
 * Using a DTO as the API contract and mapping to entity in the service layer
 * is clean architecture and eliminates these issues entirely.
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CreateOrderRequest {

    /**
     * Required. The business-assigned LR number.
     * FIX: Making this @NotNull causes Spring to return HTTP 400 with a clear
     * message if the client forgets to send it — instead of a cryptic DB error.
     */
    @NotNull(message = "lrNumber is required")
    private Long lrNumber;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate bookingDate;

    private String consignorName;
    private String consigneeName;
    private String origin;
    private String destination;
    private String vehicleNumber;
    private String materialType;
    private Integer weightKg;
    private Double freightCharge;
    private String deliveryStatus;
}
