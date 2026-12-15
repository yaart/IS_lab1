package com.example.islab1;

import com.example.islab1.imports.ImportErrorCollector;
import com.example.islab1.imports.ImportParser;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ImportParserTest {

    private static ImportParser parser;

    @BeforeAll
    static void setUp() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        parser = new ImportParser(validator);
    }

    @Test
    void acceptsPlainDecimalsIncludingTrailingZero() {
        String json = """
                {"humans":[
                  {"name":"Герой","coordinates":{"x":10.0,"y":-100.0},
                   "realHero":true,"hasToothpick":false,
                   "car":{"name":"Lada Kalina"},"mood":null,
                   "impactSpeed":100.25,"weaponType":"PISTOL"}
                ]}
                """;
        ImportParser.ParseResult result = parser.parse(json);
        assertFalse(result.errors().hasErrors(), result.errors().errors().toString());
        assertEquals(1, result.rows().size());
        assertEquals(10.0f, result.rows().get(0).x());
    }

    @Test
    void reportsExponentUnknownFieldsForbiddenIdAndDuplicates() {
        String json = """
                {"humans":[
                  {"name":"Alpha","id":5,"unknown":1,
                   "coordinates":{"x":1e2,"y":1},
                   "realHero":true,"hasToothpick":false,
                   "impactSpeed":1.0,"weaponType":"PISTOL"},
                  {"name":" alpha ","coordinates":{"x":1,"y":1},
                   "realHero":true,"hasToothpick":false,
                   "impactSpeed":1.0,"weaponType":"PISTOL"}
                ]}
                """;
        ImportParser.ParseResult result = parser.parse(json);
        assertTrue(result.errors().hasErrors());
        assertTrue(result.errors().errors().stream().anyMatch(e ->
                e.row() == 1 && "id".equals(e.field())));
        assertTrue(result.errors().errors().stream().anyMatch(e ->
                e.row() == 1 && "unknown".equals(e.field())));
        assertTrue(result.errors().errors().stream().anyMatch(e ->
                e.row() == 1 && "coordinates.x".equals(e.field())));
        assertTrue(result.errors().errors().stream().anyMatch(e ->
                e.row() == 2 && "name".equals(e.field())));
    }

    @Test
    void rejectsBrokenRootAndTrailingTokens() {
        assertTrue(parser.parse("[]").errors().hasErrors());
        assertTrue(parser.parse("{\"humans\":[{\"name\":\"A\",\"coordinates\":{\"x\":1,\"y\":1},"
                + "\"realHero\":true,\"hasToothpick\":false,\"impactSpeed\":1,"
                + "\"weaponType\":\"PISTOL\"}]} garbage").errors().hasErrors());
    }

    @Test
    void collectorKeepsFirstHundredErrorsAndTotal() {
        ImportErrorCollector collector = new ImportErrorCollector();
        for (int i = 0; i < 150; i++) {
            collector.add(i + 1, "name", "error " + i);
        }
        assertEquals(100, collector.errors().size());
        assertEquals(150, collector.totalErrors());
        assertEquals(1, collector.errors().get(0).row());
        assertEquals(100, collector.errors().get(99).row());
    }
}
