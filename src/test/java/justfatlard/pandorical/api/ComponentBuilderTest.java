package justfatlard.pandorical.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import justfatlard.pandorical.protocol.ComponentDef;
import org.junit.jupiter.api.Test;

class ComponentBuilderTest {

	/** A colour looked up and not found once took the server down as the screen was built. */
	@Test
	void aNullPropIsLeftUnset() {
		ComponentDef button = new ComponentBuilder("b", ComponentType.BUTTON)
			.prop(ComponentType.PROP_ACCENT, "#FF0000")
			.prop(ComponentType.PROP_ACCENT, (String) null)
			.prop(ComponentType.PROP_LABEL, "Go")
			.build();
		assertFalse(button.props().containsKey(ComponentType.PROP_ACCENT));
		assertEquals("Go", button.props().get(ComponentType.PROP_LABEL));
	}
}
