package justfatlard.pandorical.client.animation;

/**
 * Carried by an entity's swing: whether it started while the last swing was still under way, as
 * holding the button to mine starts one every half swing, rather than from rest.
 */
public interface SwingContinuation {
	boolean pandorical$continues();
}
