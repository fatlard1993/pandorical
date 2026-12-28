package justfatlard.pandorical.api;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The marks on a {@link ComponentType#TILE_MAP}, as the text a prop carries. */
public final class TileMapMarks {
    private TileMapMarks() {}

    /** Under the 32767 characters a prop may hold, whatever the characters. */
    private static final int MOST_BYTES = 32000;
    private static final int LONGEST_LABEL = 64;

    /**
     * @param icon   a map decoration's sprite id, such as {@code minecraft:red_banner}, or empty for a diamond
     * @param color  the diamond's, as ARGB
     * @param player whose face to draw instead of either, or null
     * @param label  its name, or empty
     */
    public record Mark(int x, int z, String icon, int color, UUID player, String label) {
        public static Mark icon(int x, int z, String icon, int color, String label) {
            return new Mark(x, z, icon == null ? "" : icon, color, null, label);
        }

        public static Mark face(int x, int z, UUID player, String label) {
            return new Mark(x, z, "", 0xFFFFFFFF, player, label);
        }
    }

    /** As many of the marks as fit in one prop, the first ones first. */
    public static String encode(List<Mark> marks) {
        StringBuilder out = new StringBuilder();
        int bytes = 0;
        for (Mark mark : marks) {
            String label = mark.label() == null ? "" : mark.label().replaceAll("\\p{Cntrl}", " ");
            if (label.length() > LONGEST_LABEL) {
                int end = Character.isHighSurrogate(label.charAt(LONGEST_LABEL - 1)) ? LONGEST_LABEL - 1 : LONGEST_LABEL;
                label = label.substring(0, end) + "...";
            }
            String line = mark.x() + "\t" + mark.z() + "\t" + mark.icon() + "\t" + Integer.toHexString(mark.color()) + "\t"
                + (mark.player() == null ? "" : mark.player()) + "\t" + label + "\n";
            bytes += line.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            if (bytes > MOST_BYTES) break;
            out.append(line);
        }
        return out.toString();
    }

    /** What {@link #encode} wrote; a line that does not read is skipped. */
    public static List<Mark> decode(String text) {
        List<Mark> out = new ArrayList<>();
        for (String line : text.split("\n")) {
            String[] parts = line.split("\t", 6);
            if (parts.length < 6) continue;
            try {
                out.add(new Mark(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), parts[2],
                    Integer.parseUnsignedInt(parts[3], 16), parts[4].isEmpty() ? null : UUID.fromString(parts[4]), parts[5]));
            } catch (IllegalArgumentException unreadable) {
                continue;
            }
        }
        return out;
    }
}
