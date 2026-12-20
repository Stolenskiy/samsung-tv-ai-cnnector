package dev.tvagent.tv;

/**
 * Fields of {@code GET /api/v2/} that tools report. Values are the TV's own strings; a missing
 * field is {@code null}.
 */
public record DeviceInfo(
        String modelName,
        String modelCode,
        String tvName,
        String os,
        String apiVersion,
        String powerState,
        String networkType,
        boolean tokenAuthSupport) {
}
