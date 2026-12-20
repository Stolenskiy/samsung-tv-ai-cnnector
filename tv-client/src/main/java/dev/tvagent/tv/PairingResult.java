package dev.tvagent.tv;

/** Outcome of {@link RemoteChannel#pair}. */
public sealed interface PairingResult {

    /**
     * The TV let the client in.
     *
     * @param pairing     what to store for the TV
     * @param tokenIssued whether the TV sent a new token (a prompt was answered, or the token was renewed)
     */
    record Paired(Pairing pairing, boolean tokenIssued) implements PairingResult {
    }

    /** Pairing failed; {@code detail} never contains the token. */
    record Failed(ChannelFailure failure, String detail) implements PairingResult {
    }
}
