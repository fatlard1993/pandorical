package justfatlard.pandorical.client.animation;

/**
 * Carried by an armed entity's render state: how far, in degrees, the swinging arm is drawn back by
 * its swing style this frame, 0 for none.
 */
public interface SwingDrawBack {
	void pandorical$setDrawBack(float degrees);

	float pandorical$getDrawBack();
}
