package Model.Database;

import org.json.JSONArray;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * The manual print code files ({@code <databaseDir>/printcode_manual/*.json}, {@code card-database.md} section 7 point
 * 5): each maps a full print code to a Konami ID, to a list of Konami IDs when the code names several cards
 * ({@code [S4-131]}), or to {@code null} while it is not filled in. The application only reads them.
 */
final class ManualPrintCodes {

    static final String DIRECTORY_NAME = "printcode_manual";
    private static final Logger logger = LoggerFactory.getLogger(ManualPrintCodes.class);

    private ManualPrintCodes() {
    }

    /**
     * @return print code to Konami IDs, in file order; empty when the folder does not exist
     */
    static Map<String, List<Integer>> read(Path folder) {
        Map<String, List<Integer>> codes = new TreeMap<>();
        if (!Files.isDirectory(folder)) {
            return codes;
        }
        try (Stream<Path> files = Files.list(folder)) {
            files.filter(file -> file.getFileName().toString().endsWith(".json"))
                    .sorted()
                    .forEach(file -> readFile(file, codes));
        } catch (IOException exception) {
            logger.warn("The manual print code folder {} cannot be read: {}", folder, exception.getMessage());
        }
        return codes;
    }

    private static void readFile(Path file, Map<String, List<Integer>> codes) {
        JSONObject content;
        try {
            content = new JSONObject(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException exception) {
            logger.warn("The manual print code file {} cannot be read: {}", file, exception.getMessage());
            return;
        }
        for (String printCode : content.keySet()) {
            if (content.isNull(printCode)) {
                continue;
            }
            try {
                List<Integer> konamiIds = parseValue(content.get(printCode));
                if (!konamiIds.isEmpty()) {
                    codes.put(printCode.trim().toUpperCase(), konamiIds);
                }
            } catch (RuntimeException exception) {
                logger.warn("Invalid value for {} in {}: {}", printCode, file, exception.getMessage());
            }
        }
    }

    private static List<Integer> parseValue(Object value) {
        List<Object> items = value instanceof JSONArray array ? array.toList() : List.of(value);
        List<Integer> konamiIds = new ArrayList<>();
        for (Object item : items) {
            int konamiId = Integer.parseInt(String.valueOf(item).trim());
            if (!konamiIds.contains(konamiId)) {
                konamiIds.add(konamiId);
            }
        }
        return konamiIds;
    }
}
