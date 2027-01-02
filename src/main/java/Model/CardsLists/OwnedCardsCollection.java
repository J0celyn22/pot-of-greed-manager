package Model.CardsLists;

import Utils.PriceFormat;

import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public class OwnedCardsCollection implements CardsListFile {
    private List<Box> ownedCollection;

    public OwnedCardsCollection(String filePathStr) throws Exception {
        List<String> collectionFileList = CardsListFile.readFile(filePathStr);
        this.ownedCollection = new ArrayList<>();
        // The boxes open at each depth, index = depth: the last element is the box that receives
        // the categories and cards that follow.
        List<Box> openBoxes = new ArrayList<>();

        for (String line : collectionFileList) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) {
                continue;
            }
            // Only skip pure comment lines — TKN cards, EN-only codes, etc. are valid

            if (trimmed.startsWith("=")) {
                // Box header — strip decorators and store clean name; the number of leading '='
                // gives the depth (5 + 3 x depth), a deeper box becomes a sub-box of the open box above
                Box newBox = new Box(extractName(trimmed, '='));
                int depth = Math.min(depthOfBoxLine(trimmed), openBoxes.size());
                if (depth == 0) {
                    this.ownedCollection.add(newBox);
                } else {
                    openBoxes.get(depth - 1).getSubBoxes().add(newBox);
                }
                while (openBoxes.size() > depth) {
                    openBoxes.remove(openBoxes.size() - 1);
                }
                openBoxes.add(newBox);
            } else if (trimmed.startsWith("-")) {
                // Category header — strip decorators and store clean name
                if (!openBoxes.isEmpty()) {
                    openBoxes.get(openBoxes.size() - 1).AddCategory(extractName(trimmed, '-'));
                }
            } else {
                // Card line
                if (!openBoxes.isEmpty()) {
                    try {
                        openBoxes.get(openBoxes.size() - 1).AddCardToLastCategory(new CardElement(trimmed));
                    } catch (Exception ignored) {
                    }
                }
            }
        }
    }

    public OwnedCardsCollection() {
        this.ownedCollection = new ArrayList<>();
    }

    // --- utility ---

    /**
     * Strips only the leading and trailing decorator characters (= or -)
     * from a raw file line, preserving hyphens inside the name.
     */
    /**
     * Depth of a box header line: the writer puts {@code 5 + 3 x depth} leading '=' characters,
     * so a line with fewer than 5 of them (hand-written files) is a top-level box.
     */
    private static int depthOfBoxLine(String line) {
        int leading = 0;
        while (leading < line.length() && line.charAt(leading) == '=') {
            leading++;
        }
        if (leading < 5) {
            return 0;
        }
        return (leading - 5) / 3;
    }

    public static String extractName(String s, char decorator) {
        int start = 0;
        while (start < s.length() && s.charAt(start) == decorator) {
            start++;
        }
        int end = s.length();
        while (end > start && s.charAt(end - 1) == decorator) {
            end--;
        }
        return s.substring(start, end).trim();
    }

    /**
     * Box header: [leading '='*count][name][trailing '=']
     * leading  = 5 + depth*3 (depth 0 = top level)
     * total    = 50, but always at least leading + name.length + 3
     */
    private static String formatBoxLine(String name, int depth) {
        int leading = 5 + depth * 3;
        int trailing = Math.max(3, 50 - leading - name.length());
        return "=".repeat(leading) + name + "=".repeat(trailing);
    }

    /**
     * Category header: ---[name][trailing '-']
     * total = 50, but always at least 3 + name.length + 3
     */
    private static String formatCategoryLine(String name) {
        int trailing = Math.max(3, 50 - 3 - name.length());
        return "---" + name + "-".repeat(trailing);
    }

    /**
     * Recursively writes a box and all its categories and sub-boxes to the given writer.
     */
    private static void writeBox(PrintWriter writer, Box box, int depth) {
        String boxName = box.getName() == null ? "" : box.getName();
        writer.println(formatBoxLine(boxName, depth));

        for (CardsGroup group : box.getContent()) {
            String groupName = group.getName() == null ? "" : group.getName();
            // Only write the category header if the group has a name.
            // Unnamed groups arise from boxes where cards appear directly (no category line).
            if (!groupName.isEmpty()) {
                writer.println(formatCategoryLine(groupName));
            }
            for (CardElement card : group.getCardList()) {
                String cardLine = card.toCollectionString();
                if (cardLine != null && !cardLine.isEmpty()) {
                    writer.println(cardLine);
                }
            }
        }

        if (box.getSubBoxes() != null) {
            for (Box subBox : box.getSubBoxes()) {
                writeBox(writer, subBox, depth + 1);
            }
        }
    }

    // --- public API ---

    public List<Box> getOwnedCollection() {
        return ownedCollection;
    }

    public void setOwnedCollection(List<Box> ownedCollection) {
        this.ownedCollection = ownedCollection;
    }

    private static int countCategories(Box box) {
        int count = box.getContent().size();
        if (box.getSubBoxes() != null) {
            for (Box subBox : box.getSubBoxes()) {
                count += countCategories(subBox);
            }
        }
        return count;
    }

    /**
     * Adds the cards of the box, then those of its sub-boxes, in the order they are written.
     */
    private static void addCardsOfBox(Box box, List<CardElement> result) {
        for (CardsGroup group : box.getContent()) {
            result.addAll(group.getCardList());
        }
        if (box.getSubBoxes() != null) {
            for (Box subBox : box.getSubBoxes()) {
                addCardsOfBox(subBox, result);
            }
        }
    }

    public void addBox(String boxName) {
        this.ownedCollection.add(new Box(boxName));
    }

    public void addCategoryToLastBox(String categoryName) {
        this.ownedCollection.get(this.ownedCollection.size() - 1).AddCategory(categoryName);
    }

    public void addCardToLastBox(CardElement card) {
        this.ownedCollection.get(this.ownedCollection.size() - 1).AddCardToLastCategory(card);
    }

    public void SaveCollection(String filePathStr) throws Exception {
        try (PrintWriter writer = new PrintWriter(filePathStr, StandardCharsets.UTF_8)) {
            for (Box box : this.ownedCollection) {
                writeBox(writer, box, 0);
            }
        }
    }

    private static float priceOfBox(Box box) {
        float total = PriceFormat.parse(box.getPrice());
        if (box.getSubBoxes() != null) {
            for (Box subBox : box.getSubBoxes()) {
                total += priceOfBox(subBox);
            }
        }
        return total;
    }

    /**
     * Returns the total number of card categories (CardsGroups) across all boxes.
     * For a count of individual cards, use {@link #getCardCount()}.
     */
    public int getCategoryCount() {
        int count = 0;
        for (Box box : ownedCollection) {
            count += countCategories(box);
        }
        return count;
    }

    /**
     * Returns a flat list of every CardElement across all boxes and categories.
     */
    public List<CardElement> toList() {
        List<CardElement> result = new ArrayList<>();
        for (Box box : ownedCollection) {
            addCardsOfBox(box, result);
        }
        return result;
    }

    private static void addCategoriesOfBox(Box box, Map<CardElement, String> result) {
        for (CardsGroup group : box.getContent()) {
            String name = group.getName() == null || group.getName().isBlank() ? box.getName() : group.getName();
            if (name != null) {
                group.getCardList().forEach(card -> result.put(card, name));
            }
        }
        if (box.getSubBoxes() != null) {
            box.getSubBoxes().forEach(subBox -> addCategoriesOfBox(subBox, result));
        }
    }

    /**
     * The name each card of {@link #toList()} is filed under: that of its category, or, for a card directly in a Box
     * (in an unnamed category), that of the Box. A card filed under no name is absent.
     */
    Map<CardElement, String> categoryByCard() {
        Map<CardElement, String> result = new IdentityHashMap<>();
        for (Box box : ownedCollection) {
            addCategoriesOfBox(box, result);
        }
        return result;
    }

    /**
     * Returns the total number of individual cards across all boxes.
     */
    public int getCardCount() {
        return toList().size();
    }

    public String getPrice() {
        float total = 0;
        for (Box box : ownedCollection) {
            total += priceOfBox(box);
        }
        return PriceFormat.format2(total);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        for (Box box : ownedCollection) {
            sb.append(box.toString()).append('\n');
        }
        return sb.toString();
    }
}