package com.keepsense.imports.service;

import com.keepsense.imports.domain.ImportEntity;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.commons.csv.DuplicateHeaderMode;

/**
 * Разбор CSV (FR-IMP-4): UTF-8 с BOM и без, разделитель {@code ,} или {@code ;} определяется автоматически,
 * лимиты 10 МБ и 50 000 строк, номера строк — как в файле (шапка — строка 1).
 *
 * <p>Ничего не пишет в домен: результат разбора — строки и список колонок. Решение «создать/обновить/пропустить»
 * принимает {@link ImportApplier}.
 */
public final class ImportParser {

    /** FR-IMP-4: не больше 10 МБ. */
    public static final long MAX_BYTES = 10L * 1024 * 1024;

    /** FR-IMP-4: не больше 50 000 строк данных. */
    public static final int MAX_ROWS = 50_000;

    public record ParsedRow(int number, Map<String, String> values) {

        public String get(String key) {
            String value = values.get(key);
            return value == null || value.isBlank() ? null : value.trim();
        }
    }

    public record ParsedFile(List<String> columns, List<String> unmappedColumns, List<ParsedRow> rows) {}

    private ImportParser() {}

    public static void assertSize(long bytes) {
        if (bytes > MAX_BYTES) {
            throw new ApiException(
                    ApiErrorCode.IMPORT_TOO_LARGE,
                    "Файл больше 10 МБ. Разделите его на части — импорт ограничен 10 МБ и 50 000 строк");
        }
    }

    public static ParsedFile parse(byte[] content, ImportEntity entity) {
        if (content == null || content.length == 0) {
            throw invalid("Файл пустой");
        }
        assertSize(content.length);
        ImportSchema.Schema schema = ImportSchema.of(entity);
        String text = decode(content);
        if (text.startsWith(String.valueOf(ImportSchema.BOM))) {
            text = text.substring(1);
        }
        if (text.isBlank()) {
            throw invalid("Файл пустой");
        }
        char delimiter = detectDelimiter(text);
        CSVFormat format = CSVFormat.DEFAULT
                .builder()
                .setDelimiter(delimiter)
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .setIgnoreSurroundingSpaces(true)
                .setTrim(true)
                .setDuplicateHeaderMode(DuplicateHeaderMode.ALLOW_ALL)
                .build();

        List<String> canonical = new ArrayList<>();
        List<String> unmapped = new ArrayList<>();
        Map<String, String> headerToKey = new LinkedHashMap<>();
        try (CSVParser parser = CSVParser.parse(new StringReader(text), format)) {
            for (String header : parser.getHeaderNames()) {
                var column = schema.match(header);
                if (column.isPresent()) {
                    if (!canonical.contains(column.get().key())) {
                        canonical.add(column.get().key());
                    }
                    headerToKey.put(header, column.get().key());
                } else if (!header.isBlank() && !unmapped.contains(header)) {
                    unmapped.add(header);
                }
            }
            if (headerToKey.isEmpty()) {
                throw invalid("Не найдено ни одной известной колонки. Скачайте шаблон и заполните его заголовки");
            }
            List<ParsedRow> rows = new ArrayList<>();
            int rowNumber = 1;
            for (CSVRecord record : parser) {
                rowNumber++;
                if (rows.size() >= MAX_ROWS) {
                    throw new ApiException(
                            ApiErrorCode.IMPORT_TOO_LARGE,
                            "Больше 50 000 строк. Разделите файл на части");
                }
                Map<String, String> values = new LinkedHashMap<>();
                for (Map.Entry<String, String> entry : headerToKey.entrySet()) {
                    values.put(entry.getValue(), record.get(entry.getKey()));
                }
                rows.add(new ParsedRow(rowNumber, values));
            }
            return new ParsedFile(List.copyOf(canonical), List.copyOf(unmapped), List.copyOf(rows));
        } catch (ApiException e) {
            throw e;
        } catch (IOException | IllegalStateException e) {
            throw invalid("Не удалось разобрать CSV: " + e.getMessage());
        }
    }

    private static String decode(byte[] content) {
        int offset = 0;
        if (content.length >= 3
                && (content[0] & 0xFF) == 0xEF
                && (content[1] & 0xFF) == 0xBB
                && (content[2] & 0xFF) == 0xBF) {
            offset = 3;
        }
        try {
            var decoder = StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            CharBuffer decoded = decoder.decode(ByteBuffer.wrap(content, offset, content.length - offset));
            return decoded.toString();
        } catch (CharacterCodingException e) {
            throw invalid("Файл должен быть в кодировке UTF-8 (с BOM или без). Сохраните его как CSV UTF-8");
        }
    }

    /** Разделитель — тот, которого больше в первой строке; кавычки при подсчёте игнорируются. */
    static char detectDelimiter(String text) {
        int comma = 0;
        int semicolon = 0;
        boolean quoted = false;
        for (int index = 0; index < text.length(); index++) {
            char current = text.charAt(index);
            if (current == '"') {
                quoted = !quoted;
            } else if (!quoted && (current == '\n' || current == '\r')) {
                break;
            } else if (!quoted && current == ',') {
                comma++;
            } else if (!quoted && current == ';') {
                semicolon++;
            }
        }
        return semicolon > comma ? ';' : ',';
    }

    private static ApiException invalid(String message) {
        return new ApiException(ApiErrorCode.IMPORT_INVALID_FORMAT, message);
    }
}
