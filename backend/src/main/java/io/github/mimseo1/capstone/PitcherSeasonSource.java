package io.github.mimseo1.capstone;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVRecord;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.PushbackReader;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

@Component
class PitcherSeasonSource {

    private static final String BASELINE_CSV = "all_pitchers_simulation_results.csv";
    private static final String OPTIMIZED_CSV = "pitchers_simulation_optimized_weights.csv";
    private static final String WORKBOOK = "졸프용 데이터베이스.xlsx";

    record Key(String sourceName, int season) {
    }

    record Entry(Key key, List<String> teams, SeasonStats stats) {
    }

    List<Entry> read(Path dataDir, Integer season) throws IOException {
        var baseline = readCsv(dataDir.resolve(BASELINE_CSV), season, row -> new SeasonStats(
                0, number(row, "PAI(100)"), number(row, "ERA*"), number(row, "FIP*"),
                number(row, "K/9"), number(row, "BB/9"), number(row, "HR/9")));
        var optimized = readCsv(dataDir.resolve(OPTIMIZED_CSV), season, row -> number(row, "PAI(100)_optimized"));
        var teams = readTeams(dataDir.resolve(WORKBOOK), season);

        if (baseline.isEmpty()) {
            throw new IOException("No pitcher records found for requested season: " + season);
        }
        if (!baseline.keySet().equals(optimized.keySet()) || !baseline.keySet().equals(teams.keySet())) {
            throw new IOException("Pitcher-season keys differ across ranking CSVs and workbook");
        }
        return baseline.keySet().stream()
                .map(key -> new Entry(key, List.copyOf(teams.get(key)), baseline.get(key).withPai(optimized.get(key))))
                .toList();
    }

    private <T> Map<Key, T> readCsv(Path file, Integer season, Function<CSVRecord, T> map) throws IOException {
        var result = new HashMap<Key, T>();
        var format = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).get();
        try (var reader = new PushbackReader(Files.newBufferedReader(file))) {
            int first = reader.read();
            if (first != -1 && first != 0xFEFF) {
                reader.unread(first);
            }
            try (var parser = format.parse(reader)) {
                for (var row : parser) {
                    try {
                        int year = Integer.parseInt(row.get("연도"));
                        if (season != null && year != season) {
                            continue;
                        }
                        var key = new Key(required(row.get("투수명")), year);
                        var value = map.apply(row);
                        var previous = result.putIfAbsent(key, value);
                        if (previous != null && !previous.equals(value)) {
                            throw new IllegalArgumentException("Conflicting statistics for " + key);
                        }
                    } catch (IllegalArgumentException e) {
                        throw new IOException(file + ", record " + row.getRecordNumber() + ": " + e.getMessage(), e);
                    }
                }
            }
        }
        return result;
    }

    private Map<Key, Set<String>> readTeams(Path file, Integer season) throws IOException {
        var teams = new HashMap<Key, Set<String>>();
        try (var workbook = new ReadableWorkbook(file.toFile());
             var rows = workbook.findSheet("투수보정").orElseThrow(
                     () -> new IOException("Missing pitcher sheet: " + file)).openStream()) {
            var iterator = rows.iterator();
            if (!iterator.hasNext()) {
                throw new IOException("Empty pitcher sheet: " + file);
            }
            Row header = iterator.next();
            int nameColumn = column(header, "선수명");
            int yearColumn = column(header, "연도");
            int teamColumn = column(header, "팀");
            while (iterator.hasNext()) {
                var row = iterator.next();
                var name = row.getCellText(nameColumn).strip();
                var yearText = row.getCellText(yearColumn);
                if (name.isEmpty() && yearText.isBlank()) {
                    continue;
                }
                try {
                    int year = new BigDecimal(yearText.strip()).intValueExact();
                    if (season == null || year == season) {
                        teams.computeIfAbsent(new Key(required(name), year), ignored -> new TreeSet<>())
                                .add(required(row.getCellText(teamColumn)));
                    }
                } catch (IllegalArgumentException | ArithmeticException e) {
                    throw new IOException(file + ", row " + row.getRowNum() + ": " + e.getMessage(), e);
                }
            }
        }
        return teams;
    }

    private int column(Row header, String name) throws IOException {
        for (int index = 0; index < header.getCellCount(); index++) {
            if (header.getCellText(index).strip().equals(name)) {
                return index;
            }
        }
        throw new IOException("Missing pitcher sheet column: " + name);
    }

    private static String required(String value) {
        if (value.isBlank()) {
            throw new IllegalArgumentException("Required value is empty");
        }
        return value.strip();
    }

    private static double number(CSVRecord row, String column) {
        double value = Double.parseDouble(row.get(column));
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("Invalid number in " + column);
        }
        return value;
    }
}
