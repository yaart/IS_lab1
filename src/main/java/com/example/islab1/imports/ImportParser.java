package com.example.islab1.imports;

import com.example.islab1.entity.Mood;
import com.example.islab1.entity.WeaponType;
import com.example.islab1.service.NameNormalizer;
import com.example.islab1.validation.FiniteDecimal;
import com.example.islab1.validation.PlainDecimalDeserializer;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class ImportParser {

    public static final int MAX_ROWS = 10_000;

    private static final Set<String> ROOT_FIELDS = Set.of("humans");
    private static final Set<String> HUMAN_FIELDS = Set.of(
            "name", "coordinates", "realHero", "hasToothpick", "car", "mood",
            "impactSpeed", "weaponType");
    private static final Set<String> COORDINATES_FIELDS = Set.of("x", "y");
    private static final Set<String> CAR_FIELDS = Set.of("name");

    private final Validator validator;

    @SuppressWarnings("deprecation")
    private final ObjectMapper mapper = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            // Keep the literal scale from the file: otherwise Jackson normalizes
            // 100.0 to 1E+2 and the plain-decimal check rejects valid input.
            .nodeFactory(JsonNodeFactory.withExactBigDecimals(true))
            .build();

    public ParseResult parse(String json) {
        ImportErrorCollector errors = new ImportErrorCollector();
        List<ParsedHuman> rows = new ArrayList<>();

        JsonNode root;
        try {
            root = mapper.readTree(json);
        } catch (JsonProcessingException ex) {
            errors.add(0, "file", "Некорректный JSON: " + cleanMessage(ex));
            return new ParseResult(rows, errors, 0);
        } catch (Exception ex) {
            errors.add(0, "file", "Не удалось прочитать файл: " + cleanMessage(ex));
            return new ParseResult(rows, errors, 0);
        }

        if (root == null || !root.isObject()) {
            errors.add(0, "file", "Корневой элемент JSON должен быть объектом с полем humans");
            return new ParseResult(rows, errors, 0);
        }

        checkUnknownFields(root, ROOT_FIELDS, "", 0, errors);

        JsonNode humans = root.get("humans");
        if (humans == null || humans.isNull()) {
            errors.add(0, "humans", "Поле humans обязательно");
            return new ParseResult(rows, errors, 0);
        }
        if (!humans.isArray()) {
            errors.add(0, "humans", "Поле humans должно быть массивом");
            return new ParseResult(rows, errors, 0);
        }
        if (humans.isEmpty()) {
            errors.add(0, "humans", "Массив humans не должен быть пустым");
            return new ParseResult(rows, errors, 0);
        }
        if (humans.size() > MAX_ROWS) {
            errors.add(0, "humans", "Слишком много записей: " + humans.size()
                    + " (максимум " + MAX_ROWS + ")");
            return new ParseResult(rows, errors, humans.size());
        }

        Map<String, Integer> firstNameRows = new HashMap<>();
        for (int index = 0; index < humans.size(); index++) {
            int row = index + 1;
            JsonNode humanNode = humans.get(index);
            if (humanNode == null || !humanNode.isObject()) {
                errors.add(row, "humans", "Элемент должен быть объектом");
                continue;
            }
            int before = errors.totalErrors();
            ParsedHuman parsed = parseHuman(humanNode, row, firstNameRows, before, errors);
            if (parsed != null && errors.totalErrors() == before) {
                rows.add(parsed);
            }
        }

        return new ParseResult(rows, errors, humans.size());
    }

    private ParsedHuman parseHuman(JsonNode node, int row, Map<String, Integer> firstNameRows,
                                   int errorsBeforeRow, ImportErrorCollector errors) {
        checkUnknownFields(node, HUMAN_FIELDS, "", row, errors);

        String name = null;
        String nameField = "name";
        JsonNode nameNode = node.get("name");
        if (nameNode == null || nameNode.isNull()) {
            errors.add(row, nameField, "Имя обязательно");
        } else if (!nameNode.isTextual()) {
            errors.add(row, nameField, "Имя должно быть строкой");
        } else {
            name = NameNormalizer.canonical(nameNode.asText());
            if (name == null) {
                errors.add(row, nameField, "Имя не должно быть пустым");
            } else {
                String normalized = NameNormalizer.normalize(name);
                Integer firstRow = firstNameRows.putIfAbsent(normalized, row);
                if (firstRow != null) {
                    errors.add(row, nameField,
                            "Дублирующееся имя героя в файле (впервые в строке " + firstRow + ")");
                }
            }
        }

        Float x = null;
        Float y = null;
        JsonNode coordinates = node.get("coordinates");
        if (coordinates == null || coordinates.isNull()) {
            errors.add(row, "coordinates", "Координаты обязательны");
        } else if (!coordinates.isObject()) {
            errors.add(row, "coordinates", "Координаты должны быть объектом");
        } else {
            checkUnknownFields(coordinates, COORDINATES_FIELDS, "coordinates", row, errors);
            x = parseDecimal(coordinates.get("x"), "coordinates.x", row, XValue.class, errors);
            y = parseDecimal(coordinates.get("y"), "coordinates.y", row, YValue.class, errors);
        }

        Boolean realHero = parseRequiredBoolean(node, "realHero", row, errors);
        Boolean hasToothpick = parseRequiredBoolean(node, "hasToothpick", row, errors);

        String carName = null;
        JsonNode car = node.get("car");
        if (car != null && !car.isNull()) {
            if (!car.isObject()) {
                errors.add(row, "car", "Машина должна быть объектом или null");
            } else {
                checkUnknownFields(car, CAR_FIELDS, "car", row, errors);
                JsonNode carNameNode = car.get("name");
                if (carNameNode == null || carNameNode.isNull()) {
                    errors.add(row, "car.name", "Название машины обязательно");
                } else if (!carNameNode.isTextual()) {
                    errors.add(row, "car.name", "Название машины должно быть строкой");
                } else {
                    carName = NameNormalizer.canonical(carNameNode.asText());
                    if (carName == null) {
                        errors.add(row, "car.name", "Название машины не должно быть пустым");
                    }
                }
            }
        }

        Mood mood = null;
        JsonNode moodNode = node.get("mood");
        if (moodNode != null && !moodNode.isNull()) {
            if (!moodNode.isTextual()) {
                errors.add(row, "mood", "Настроение должно быть строкой");
            } else {
                try {
                    mood = Mood.valueOf(moodNode.asText());
                } catch (IllegalArgumentException ex) {
                    errors.add(row, "mood", "Недопустимое настроение. Допустимо: SADNESS, APATHY, CALM, FRENZY");
                }
            }
        }

        Float impactSpeed = parseDecimal(node.get("impactSpeed"), "impactSpeed", row,
                SpeedValue.class, errors);

        WeaponType weaponType = null;
        JsonNode weaponNode = node.get("weaponType");
        if (weaponNode == null || weaponNode.isNull()) {
            errors.add(row, "weaponType", "Тип оружия обязателен");
        } else if (!weaponNode.isTextual()) {
            errors.add(row, "weaponType", "Тип оружия должен быть строкой");
        } else {
            try {
                weaponType = WeaponType.valueOf(weaponNode.asText());
            } catch (IllegalArgumentException ex) {
                errors.add(row, "weaponType", "Недопустимый тип оружия. Допустимо: PISTOL, KNIFE, BAT");
            }
        }

        if (errors.totalErrors() > errorsBeforeRow) {
            return null;
        }

        return new ParsedHuman(row, name, x, y,
                Boolean.TRUE.equals(realHero), Boolean.TRUE.equals(hasToothpick),
                carName, mood, impactSpeed, weaponType);
    }

    private Boolean parseRequiredBoolean(JsonNode node, String field, int row, ImportErrorCollector errors) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            errors.add(row, field, "Поле обязательно");
            return null;
        }
        if (!value.isBoolean()) {
            errors.add(row, field, "Поле должно быть boolean");
            return null;
        }
        return value.booleanValue();
    }

    private <T extends DecimalHolder> Float parseDecimal(JsonNode node, String field, int row,
                                                         Class<T> holderType, ImportErrorCollector errors) {
        if (node == null || node.isNull()) {
            errors.add(row, field, "Поле обязательно");
            return null;
        }
        if (!node.isNumber() && !node.isTextual()) {
            errors.add(row, field, "Ожидается число в обычной десятичной записи");
            return null;
        }
        try {
            ObjectNode holderNode = mapper.createObjectNode();
            holderNode.set("value", node);
            T holder = mapper.treeToValue(holderNode, holderType);
            Set<ConstraintViolation<T>> violations = validator.validate(holder);
            if (!violations.isEmpty()) {
                errors.add(row, field, violations.iterator().next().getMessage());
                return null;
            }
            Float value = holder.getValue();
            if (value == null) {
                errors.add(row, field, "Поле обязательно");
                return null;
            }
            if (!Float.isFinite(value)) {
                errors.add(row, field, "Число должно быть конечным");
                return null;
            }
            return value;
        } catch (JsonProcessingException ex) {
            errors.add(row, field, cleanMessage(ex));
            return null;
        }
    }

    private void checkUnknownFields(JsonNode node, Set<String> allowed, String prefix, int row,
                                    ImportErrorCollector errors) {
        Set<String> names = new LinkedHashSet<>();
        node.fieldNames().forEachRemaining(names::add);
        for (String name : names) {
            if (allowed.contains(name)) {
                continue;
            }
            String field = prefix.isEmpty() ? name : prefix + "." + name;
            if ("id".equals(name) || "creationDate".equals(name)) {
                errors.add(row, field, "Поле запрещено при импорте");
            } else {
                errors.add(row, field, "Неизвестное поле");
            }
        }
    }

    private String cleanMessage(Throwable ex) {
        String message = ex instanceof JsonProcessingException jpe
                ? jpe.getOriginalMessage()
                : ex.getMessage();
        if (message == null || message.isBlank()) {
            message = "некорректное значение";
        }
        int location = message.indexOf(" at [Source:");
        if (location > 0) {
            message = message.substring(0, location);
        }
        return message.length() > 500 ? message.substring(0, 500) + "…" : message;
    }

    public record ParseResult(List<ParsedHuman> rows, ImportErrorCollector errors, int totalRows) {
    }

    public interface DecimalHolder {
        Float getValue();
    }

    @Getter
    @Setter
    public static class XValue implements DecimalHolder {
        @JsonDeserialize(using = PlainDecimalDeserializer.class)
        @FiniteDecimal(integer = 3, fraction = 2, message = "X: не более 3 цифр до запятой и 2 после")
        @Max(value = 256, message = "X должен быть ≤ 256")
        private Float value;
    }

    @Getter
    @Setter
    public static class YValue implements DecimalHolder {
        @JsonDeserialize(using = PlainDecimalDeserializer.class)
        @FiniteDecimal(integer = 6, fraction = 2, message = "Y: не более 6 цифр до запятой и 2 после")
        @DecimalMin(value = "-533", inclusive = false, message = "Y должен быть > -533")
        private Float value;
    }

    @Getter
    @Setter
    public static class SpeedValue implements DecimalHolder {
        @JsonDeserialize(using = PlainDecimalDeserializer.class)
        @FiniteDecimal(integer = 3, fraction = 2, message = "Скорость удара: не более 3 цифр до запятой и 2 после")
        @Max(value = 738, message = "Скорость удара должна быть ≤ 738")
        private Float value;
    }
}
