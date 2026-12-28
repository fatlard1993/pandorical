package justfatlard.pandorical.api;

import justfatlard.pandorical.api.TileMapMarks.Mark;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Marks read back as written, whatever a player named something, and never outgrow the prop that carries them. */
class TileMapMarksTest {
    @Test
    void marksReadBackAsWritten() {
        UUID player = UUID.randomUUID();
        List<Mark> marks = List.of(Mark.icon(-5, 12, "minecraft:red_banner", 0xFFFF7A59, "Player0's home"),
            Mark.icon(1, 2, null, 0x80123456, ""), Mark.face(30_000_000, -30_000_000, player, "Player1"));
        assertEquals(marks, TileMapMarks.decode(TileMapMarks.encode(marks)));
    }

    @Test
    void aNameCannotForgeAnotherMark() {
        List<Mark> back = TileMapMarks.decode(TileMapMarks.encode(List.of(Mark.icon(1, 1, "", -1, "a\tb\n9\t9\t\tffffffff\t\tforged"))));
        assertEquals(1, back.size());
        assertEquals("a b 9 9  ffffffff  forged", back.getFirst().label());
    }

    @Test
    void tooManyMarksAreCutShortNotRefused() {
        String text = TileMapMarks.encode(Collections.nCopies(5000, Mark.icon(123456, -123456, "minecraft:orange_banner", -1, "\u6751".repeat(80))));
        assertTrue(text.length() <= 32767, "a prop holds 32767 characters, not " + text.length());
        assertTrue(TileMapMarks.decode(text).size() > 50);
    }

    @Test
    void whatDoesNotReadIsSkipped() {
        assertEquals(1, TileMapMarks.decode("x\ty\nfoo\n1\t2\t\tffffffff\tnot-a-uuid\tname\n1\t2\t\tffffffff\t\tname\n").size());
        assertEquals(0, TileMapMarks.decode("").size());
    }
}
