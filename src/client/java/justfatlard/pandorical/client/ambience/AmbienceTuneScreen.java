package justfatlard.pandorical.client.ambience;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Every strand's own volume, the ones playing now at the top, each with a button to hear it now:
 * turn the frogs down by ear, not by editing a file. {@code /ambience tune} opens it.
 */
final class AmbienceTuneScreen extends Screen {
    private static final int ROW = 22;

    private String query = "";
    private int page;

    AmbienceTuneScreen() {
        super(Component.literal("Tune each sound"));
    }

    private List<Strand> matching() {
        String q = query.toLowerCase(Locale.ROOT).strip();
        var playing = Ambience.beds();
        List<Strand> out = new ArrayList<>();
        for (Strand strand : Strands.all()) {
            if (q.isEmpty() || strand.id().toString().contains(q) || strand.family().key.contains(q)) out.add(strand);
        }
        out.sort(Comparator.comparing((Strand strand) -> !playing.contains(strand.id().toString()))
            .thenComparing(strand -> strand.id().toString()));
        return out;
    }

    @Override
    protected void init() {
        EditBox search = new EditBox(font, width / 2 - 100, 30, 200, 20, Component.literal("Search"));
        search.setHint(Component.literal("Search sounds or families"));
        search.setValue(query);
        search.setResponder(value -> {
            if (value.equals(query)) return;
            query = value;
            page = 0;
            rebuildWidgets();
        });
        addRenderableWidget(search);
        setInitialFocus(search);

        int perPage = Math.max(1, (height - 110) / ROW);
        List<Strand> strands = matching();
        int pages = Math.max(1, (strands.size() + perPage - 1) / perPage);
        page = Math.min(page, pages - 1);
        for (int i = 0; i < perPage && page * perPage + i < strands.size(); i++) {
            Strand strand = strands.get(page * perPage + i);
            addRenderableWidget(new Slider(strand, width / 2 - 150, 58 + i * ROW));
            Button listen = addRenderableWidget(Button.builder(Component.literal("▶"), b -> Ambience.audition(strand))
                .bounds(width / 2 + 130, 58 + i * ROW, 20, 20).build());
            listen.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Listen")));
            // A step borrows the sound of whatever is underfoot, so there is nothing of its own to hear.
            listen.active = strand.sound() != null;
        }

        int bottom = height - 30;
        addRenderableWidget(Button.builder(Component.literal("<"), b -> { page = Math.floorMod(page - 1, pages); rebuildWidgets(); })
            .bounds(width / 2 - 154, bottom, 40, 20).build()).active = pages > 1;
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
            .bounds(width / 2 - 50, bottom, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> { page = Math.floorMod(page + 1, pages); rebuildWidgets(); })
            .bounds(width / 2 + 114, bottom, 40, 20).build()).active = pages > 1;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(font, title, width / 2, 14, 0xFFFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        // Tuned while it plays: the ambience goes quiet while the game is paused.
        return false;
    }

    /** One strand's volume, from silent to twice what its file gives. */
    private static final class Slider extends AbstractSliderButton {
        private final Strand strand;

        Slider(Strand strand, int x, int y) {
            super(x, y, 276, 20, Component.empty(), Ambience.tune(strand) / 2.0);
            this.strand = strand;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            boolean playing = Ambience.beds().contains(strand.id().toString());
            int percent = (int) Math.round(value * 200);
            setMessage(Component.literal((playing ? "♪ " : "") + strand.id().getPath() + ": "
                + (percent == 0 ? "off" : percent + "%")));
        }

        @Override
        protected void applyValue() {
            // Snaps to steps of five, so it can be brought back to exactly as the file has it.
            double stepped = Math.round(value * 40) / 40.0;
            Ambience.setTune(strand, stepped * 2.0);
        }
    }
}
