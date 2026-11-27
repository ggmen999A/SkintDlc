package com.sixeyes.client.ai;

/** One CSV row: 52 features, 6 labels and 4 metadata columns. */
public record NeuroSample(
        NeuroFeatures features,
        NeuroLabels labels,
        long tick,
        int segmentId,
        int targetId,
        String source
) {
    public static final String HEADER = buildHeader();

    private static String buildHeader() {
        StringBuilder sb = new StringBuilder(512);
        for (String name : NeuroFeatures.NAMES) {
            sb.append(name).append(',');
        }
        for (String name : NeuroLabels.NAMES) {
            sb.append(name).append(',');
        }
        sb.append("tick,segment_id,target_id,source");
        return sb.toString();
    }

    public String toCsv() {
        StringBuilder sb = new StringBuilder(768);
        float[] values = features.toArray();
        for (float value : values) {
            append(sb, value);
            sb.append(',');
        }
        append(sb, labels.dyawNext());
        sb.append(',');
        append(sb, labels.dpitchNext());
        sb.append(',');
        append(sb, labels.click());
        sb.append(',');
        append(sb, labels.clickUvX());
        sb.append(',');
        append(sb, labels.clickUvY());
        sb.append(',');
        append(sb, labels.swingHit());
        sb.append(',');
        sb.append(tick).append(',');
        sb.append(segmentId).append(',');
        sb.append(targetId).append(',');
        sb.append(source == null ? "unknown" : source.replace(',', '_'));
        return sb.toString();
    }

    private static void append(StringBuilder sb, float value) {
        if (!Float.isFinite(value)) {
            value = 0f;
        }
        sb.append(value);
    }
}
