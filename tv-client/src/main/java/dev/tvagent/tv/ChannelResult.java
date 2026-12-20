package dev.tvagent.tv;

/** Outcome of {@link RemoteChannel#connect}. */
public sealed interface ChannelResult {

    /**
     * The channel is open; close the session when done.
     *
     * @param pairing the pairing to keep (its token may have been renewed)
     */
    record Connected(ChannelSession session, Pairing pairing) implements ChannelResult {
    }

    /** No pairing is stored for the TV; nothing was sent to it (TV-PAIR-R8). */
    record NotPaired() implements ChannelResult {
    }

    /** Connecting failed; {@code detail} never contains the token. */
    record Failed(ChannelFailure failure, String detail) implements ChannelResult {
    }
}
