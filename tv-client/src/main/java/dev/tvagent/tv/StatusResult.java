package dev.tvagent.tv;

/** Outcome of a read-only status probe. Failures are values, not exceptions. */
public sealed interface StatusResult {

    /** Milliseconds from the first request to the final answer or failure. */
    long elapsedMillis();

    /** The TV answered with its device info. */
    record Reachable(DeviceInfo info, long elapsedMillis) implements StatusResult {
    }

    /** The TV did not answer usefully. */
    record Unreachable(Reason reason, String detail, long elapsedMillis) implements StatusResult {
    }

    /** Why a TV is unreachable. */
    enum Reason {
        /** The port refused the connection (TV off, wrong address, API disabled). */
        REFUSED,
        /** No answer within the timeout (TV in deep standby, other subnet, host down). */
        TIMEOUT,
        /** The host name could not be resolved. */
        UNKNOWN_HOST,
        /** Something answered, but not with a Samsung device-info document. */
        BAD_RESPONSE,
        /** Any other network error. */
        IO_ERROR
    }
}
