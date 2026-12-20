package dev.tvagent.tv;

/** Why the remote channel could not be used (TV-PAIR-R3, R4, R6, R7). */
public enum ChannelFailure {
    /** The prompt was denied, the client is blocked, or the TV closed before letting it in. */
    UNAUTHORIZED,
    /** Nobody answered the prompt in time. */
    TIMEOUT,
    /** The channel port did not answer or the connection failed. */
    UNREACHABLE,
    /** The TV presented another certificate than the one recorded at pairing. */
    CERTIFICATE_CHANGED
}
