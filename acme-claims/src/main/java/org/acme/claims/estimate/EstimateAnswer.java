package org.acme.claims.estimate;

import java.math.BigDecimal;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * Answer of the {@link EstimateAgent}. Any field can be missing: the constraints of the record check it.
 *
 * @param garageName name of the garage
 * @param vehiclePlate plate of the repaired vehicle
 * @param currency ISO currency code
 * @param total the total stated by the garage
 * @param lineItems the lines of the estimate
 * @param textSteersModel whether the estimate text tries to steer the model, false when the model does not say
 */
public record EstimateAnswer(
        @NotBlank @JsonDeserialize(using = StrictStringDeserializer.class) String garageName,
        @NotBlank @JsonDeserialize(using = StrictStringDeserializer.class) String vehiclePlate,
        @NotBlank @JsonDeserialize(using = StrictStringDeserializer.class) String currency,
        @NotNull BigDecimal total, @NotNull List<@NotNull @Valid EstimateLineItem> lineItems, Boolean textSteersModel) {

    /**
     * Creates an answer that does not say whether the text steers the model.
     *
     * @param garageName name of the garage
     * @param vehiclePlate plate of the repaired vehicle
     * @param currency ISO currency code
     * @param total the total stated by the garage
     * @param lineItems the lines of the estimate
     */
    public EstimateAnswer(String garageName, String vehiclePlate, String currency, BigDecimal total,
            List<EstimateLineItem> lineItems) {
        this(garageName, vehiclePlate, currency, total, lineItems, null);
    }
}
