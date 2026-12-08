package justfatlard.pandorical.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.EncoderException;
import org.junit.jupiter.api.Test;

class ComponentDefLimitsTest {

	private static ComponentDef text(String id) {
		return new ComponentDef(id, "text", 0, 0, 10, 10, Map.of(), List.of());
	}

	private static ComponentDef list(int children) {
		return new ComponentDef("list", "scroll_panel", 0, 0, 10, 10, Map.of(),
			Collections.nCopies(children, text("line")));
	}

	@Test
	void aTreeOverTheChildLimitIsRefusedByName() {
		String refused = ComponentDef.refusal(list(1025));
		assertNotNull(refused);
		assertTrue(refused.contains("'list'"), refused);
		assertNull(ComponentDef.refusal(list(1024)));
	}

	/** Encoded, it would disconnect the client that decodes it, so it fails where it was built. */
	@Test
	void theEncoderRefusesWhatTheDecoderWould() {
		ByteBuf buf = Unpooled.buffer();
		assertThrows(EncoderException.class, () -> ComponentDef.STREAM_CODEC.encode(buf, list(1025)));
	}

	@Test
	void aTreeWithinTheLimitsRoundTrips() {
		ByteBuf buf = Unpooled.buffer();
		ComponentDef sent = list(1024);
		ComponentDef.STREAM_CODEC.encode(buf, sent);
		assertEquals(sent, ComponentDef.STREAM_CODEC.decode(buf));
	}

	@Test
	void aScreenOverTheRootLimitIsRefused() {
		OpenScreenS2C screen = new OpenScreenS2C("s", "t", 10, 10, false, "T",
			Collections.nCopies(1025, text("c")), Optional.empty());
		assertNotNull(screen.refusal());
		assertThrows(EncoderException.class, () -> OpenScreenS2C.STREAM_CODEC.encode(Unpooled.buffer(), screen));
	}
}
