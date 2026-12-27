package justfatlard.pandorical.client.body;

/** On a render state: the limp body it is being drawn as, or null. */
public interface RagdollHolder {
	void pandorical$setRagdoll(Ragdolls.Drawn drawn);

	Ragdolls.Drawn pandorical$getRagdoll();
}
