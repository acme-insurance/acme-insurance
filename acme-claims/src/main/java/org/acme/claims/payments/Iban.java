package org.acme.claims.payments;

/**
 * A checked IBAN: known country, the length of that country in the IBAN registry, and valid mod-97 check digits.
 * Its text form hides the number, so it never reaches a log.
 */
public final class Iban {

    private Iban() {
    }

    /**
     * Reads an IBAN. Spaces are removed and letters are put in upper case.
     *
     * @param text the IBAN as typed
     * @return the checked IBAN
     * @throws IllegalArgumentException when the country is unknown, the length is not the one of the country, or the
     *         check digits are wrong
     */
    public static Iban parse(String text) {
        throw new UnsupportedOperationException("Not implemented");
    }

    /**
     * Gives the IBAN without spaces, in upper case.
     *
     * @return the full IBAN
     */
    public String value() {
        throw new UnsupportedOperationException("Not implemented");
    }

    /**
     * Gives the last four characters, the only part that may be audited.
     *
     * @return the last four characters
     */
    public String lastFour() {
        throw new UnsupportedOperationException("Not implemented");
    }
}
