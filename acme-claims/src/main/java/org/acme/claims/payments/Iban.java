package org.acme.claims.payments;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * A checked IBAN: known country, the length of that country in the IBAN registry, and valid mod-97 check digits.
 * Its text form hides the number, so it never reaches a log.
 */
public final class Iban {

    /**
     * The IBAN registry: country code followed by the length of the IBAN of that country.
     */
    private static final String REGISTRY = """
            AD24 AE23 AL28 AT20 AZ28 BA20 BE16 BG22 BH22 BI16 BR29 BY28 CH21 CR22 CY28 CZ24 DE22 DJ27 DK18 DO28 EE20
            EG29 ES24 FI18 FK18 FO18 FR27 GB22 GE22 GI23 GL18 GR27 GT28 HR21 HU28 IE22 IL23 IQ23 IS26 IT27 JO30 KW30
            KZ20 LB28 LC32 LI21 LT20 LU20 LV21 LY25 MC27 MD24 ME22 MK19 MN20 MR27 MT31 MU30 NI28 NL18 NO15 OM23 PK24
            PL28 PS29 PT25 QA29 RO24 RS22 RU33 SA24 SC31 SD18 SE24 SI19 SK24 SM27 SO23 ST25 SV28 TL23 TN24 TR26 UA29
            VA22 VG24 XK20 YE30
            """;

    private static final Map<String, Integer> LENGTHS = Arrays.stream(REGISTRY.trim().split("\\s+"))
            .collect(Collectors.toUnmodifiableMap(entry -> entry.substring(0, 2),
                    entry -> Integer.parseInt(entry.substring(2))));

    private static final int LAST_CHARACTERS = 4;

    private final String value;

    private Iban(String value) {
        this.value = value;
    }

    /**
     * Reads an IBAN. Spaces are removed and letters are put in upper case.
     *
     * @param text the IBAN as typed
     * @return the checked IBAN
     * @throws IllegalArgumentException when the country is unknown, the length is not the one of the country, or the
     *         check digits are wrong. The message never holds the IBAN.
     */
    public static Iban parse(String text) {
        if (text == null) {
            throw new IllegalArgumentException("The IBAN is missing");
        }
        String compact = text.replace(" ", "").toUpperCase(Locale.ROOT);
        if (!compact.matches("[A-Z]{2}[0-9]{2}[A-Z0-9]{1,30}")) {
            throw new IllegalArgumentException("The IBAN has an unexpected shape");
        }
        Integer length = LENGTHS.get(compact.substring(0, 2));
        if (length == null) {
            throw new IllegalArgumentException("The country of the IBAN is unknown");
        }
        if (compact.length() != length) {
            throw new IllegalArgumentException("The IBAN does not have the length of its country");
        }
        if (remainder(compact.substring(4) + compact.substring(0, 4)) != 1) {
            throw new IllegalArgumentException("The check digits of the IBAN are wrong");
        }
        return new Iban(compact);
    }

    /**
     * Computes the number modulo 97, where each letter counts as the two digits 10 to 35.
     */
    private static int remainder(String rearranged) {
        int remainder = 0;
        for (int i = 0; i < rearranged.length(); i++) {
            int digit = Character.digit(rearranged.charAt(i), 36);
            remainder = (digit < 10 ? remainder * 10 + digit : remainder * 100 + digit) % 97;
        }
        return remainder;
    }

    /**
     * Gives the IBAN without spaces, in upper case.
     *
     * @return the full IBAN
     */
    public String value() {
        return value;
    }

    /**
     * Gives the last four characters, the only part that may be audited.
     *
     * @return the last four characters
     */
    public String lastFour() {
        return value.substring(value.length() - LAST_CHARACTERS);
    }

    /**
     * Hides the number.
     *
     * @return a text without the IBAN
     */
    @Override
    public String toString() {
        return "Iban[***]";
    }
}
