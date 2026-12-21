package org.acme.claims;

import jakarta.ws.rs.BadRequestException;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * Reads a date query parameter. The parameter is a string because a failed conversion by the framework would give a
 * 404.
 */
final class DateParameter {

    private static final LocalDate LAST_DATE = LocalDate.of(9999, 12, 31);

    private DateParameter() {
    }

    /**
     * Parses an ISO date.
     *
     * @param value the parameter, may be {@code null} or empty
     * @return the date, or {@code null} when the parameter is absent
     * @throws BadRequestException when the value is not an ISO date
     */
    static LocalDate parse(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(value);
            if (date.isAfter(LAST_DATE)) {
                throw new BadRequestException("Date after 9999-12-31");
            }
            return date;
        } catch (DateTimeParseException e) {
            throw new BadRequestException("Not an ISO date", e);
        }
    }
}
