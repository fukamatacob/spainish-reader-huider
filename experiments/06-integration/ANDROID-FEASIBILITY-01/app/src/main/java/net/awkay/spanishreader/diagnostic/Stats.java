package net.awkay.spanishreader.diagnostic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class Stats {
    private Stats() {}

    static double percentile(List<Long> values, double p) {
        if (values.isEmpty()) return -1;
        List<Long> ordered = new ArrayList<>(values);
        Collections.sort(ordered);
        int index = (int) Math.ceil(p / 100.0 * ordered.size()) - 1;
        if (index < 0) index = 0;
        if (index >= ordered.size()) index = ordered.size() - 1;
        return ordered.get(index);
    }

    static String timingJson(List<Pipeline.CaseResult> results) {
        List<Long> total = new ArrayList<>();
        List<Long> selection = new ArrayList<>();
        List<Long> bergamot = new ArrayList<>();
        List<Long> simalign = new ArrayList<>();
        List<Long> extraction = new ArrayList<>();
        Map<String, Integer> status = new LinkedHashMap<>();
        for (Pipeline.CaseResult result : results) {
            total.add(result.totalMs);
            selection.add(result.selectionMs);
            bergamot.add(result.bergamotMs);
            simalign.add(result.simalignMs);
            extraction.add(result.extractionMs);
            status.put(result.status, status.getOrDefault(result.status, 0) + 1);
        }
        return "{"
                + "\"count\":" + results.size()
                + ",\"status_counts\":" + mapJson(status)
                + ",\"total_ms\":" + series(total)
                + ",\"selection_ms\":" + series(selection)
                + ",\"bergamot_ms\":" + series(bergamot)
                + ",\"simalign_ms\":" + series(simalign)
                + ",\"extraction_ms\":" + series(extraction)
                + ",\"percentile_method\":\"nearest-rank\""
                + "}";
    }

    static String series(List<Long> values) {
        if (values.isEmpty()) return "{\"count\":0}";
        long min = Long.MAX_VALUE;
        long max = Long.MIN_VALUE;
        double sum = 0;
        for (long value : values) {
            min = Math.min(min, value);
            max = Math.max(max, value);
            sum += value;
        }
        return String.format(Locale.ROOT,
                "{\"count\":%d,\"min\":%d,\"p50\":%.1f,\"p95\":%.1f,\"max\":%d,\"mean\":%.1f}",
                values.size(), min, percentile(values, 50), percentile(values, 95), max, sum / values.size());
    }

    static String mapJson(Map<String, Integer> map) {
        StringBuilder out = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Integer> entry : map.entrySet()) {
            if (!first) out.append(',');
            first = false;
            out.append(Json.quote(entry.getKey())).append(':').append(entry.getValue());
        }
        return out.append('}').toString();
    }
}
