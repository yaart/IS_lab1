package com.example.islab1.validation;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonMappingException;

import java.io.IOException;
import java.util.regex.Pattern;

public class PlainDecimalDeserializer extends JsonDeserializer<Float> {

    private static final Pattern PLAIN_DECIMAL = Pattern.compile("^-?\\d+(?:\\.\\d+)?$");

    @Override
    public Float deserialize(JsonParser parser, DeserializationContext context) throws IOException {
        JsonToken token = parser.currentToken();
        if (token == JsonToken.VALUE_NUMBER_FLOAT || token == JsonToken.VALUE_NUMBER_INT
                || token == JsonToken.VALUE_STRING) {
            String raw = parser.getText();
            if (raw == null || !PLAIN_DECIMAL.matcher(raw.trim()).matches()) {
                throw JsonMappingException.from(parser,
                        "Допустима только обычная десятичная запись числа, без экспоненты");
            }
            float value = Float.parseFloat(raw.trim());
            if (!Float.isFinite(value)) {
                throw JsonMappingException.from(parser, "Слишком большое число");
            }
            return value;
        }
        return (Float) context.handleUnexpectedToken(Float.class, parser);
    }
}
