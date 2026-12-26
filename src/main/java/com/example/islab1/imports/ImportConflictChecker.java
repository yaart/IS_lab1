package com.example.islab1.imports;

import com.example.islab1.entity.HumanBeing;
import com.example.islab1.repository.HumanBeingRepository;
import com.example.islab1.service.NameNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class ImportConflictChecker {

    private final HumanBeingRepository humanBeingRepository;

    public ImportErrorCollector findExistingNameConflicts(List<ParsedHuman> rows) {
        List<String> normalizedNames = rows.stream()
                .map(row -> NameNormalizer.normalize(row.name()))
                .distinct()
                .toList();

        List<HumanBeing> existing = humanBeingRepository.findAllByNormalizedNameIn(normalizedNames);
        Map<String, HumanBeing> existingByName = new HashMap<>();
        for (HumanBeing human : existing) {
            String normalized = NameNormalizer.normalize(human.getName());
            if (normalized == null) {
                continue;
            }
            existingByName.merge(normalized, human,
                    (first, second) -> first.getId() <= second.getId() ? first : second);
        }

        ImportErrorCollector conflicts = new ImportErrorCollector();
        for (ParsedHuman row : rows) {
            String normalized = NameNormalizer.normalize(row.name());
            HumanBeing duplicate = normalized == null ? null : existingByName.get(normalized);
            if (duplicate != null) {
                conflicts.add(row.row(), "name",
                        "Герой с именем \"" + row.name() + "\" уже существует (#" + duplicate.getId() + ")");
            }
        }
        return conflicts;
    }
}
