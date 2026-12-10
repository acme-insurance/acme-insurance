package org.acme.claims.estimate;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;

/**
 * Reads a JSON string and rejects every other JSON value. Jackson would otherwise turn a number or a boolean into
 * text, for example the number 123 into the plate "123".
 */
public class StrictStringDeserializer extends StdDeserializer<String> {

    /**
     * Creates the deserializer.
     */
    public StrictStringDeserializer() {
        super(String.class);
    }

    @Override
    public String deserialize(JsonParser parser, DeserializationContext context) {
        if (parser.currentToken() != JsonToken.VALUE_STRING) {
            return (String) context.handleUnexpectedToken(String.class, parser);
        }
        return parser.getString();
    }
}
