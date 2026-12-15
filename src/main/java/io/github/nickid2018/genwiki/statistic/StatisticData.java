package io.github.nickid2018.genwiki.statistic;

import com.google.gson.JsonObject;
import it.unimi.dsi.fastutil.longs.LongList;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Slf4j
public final class StatisticData {
    public long chunkCount;
    public long minHeight;
    public long maxHeight;
    public List<JsonObject> meta = new ArrayList<>();
    public Map<String, LongList> counts = new TreeMap<>();
    public Map<String, BlockPosSeedEntry> maxPositions = new TreeMap<>();
    public Map<String, BlockPosSeedEntry> minPositions = new TreeMap<>();

    public void mergeFrom(StatisticData other) {
        if (this.minHeight != other.minHeight || this.maxHeight != other.maxHeight) {
            log.error("Cannot merge StatisticData with different height ranges, skipped");
            return;
        }
        other.counts.forEach((key, value) -> {
            if (!this.counts.containsKey(key)) {
                this.counts.put(key, value);
                return;
            }
            LongList list = this.counts.get(key);
            if (list.size() != value.size()) {
                log.error("Cannot merge StatisticData with different count sizes for key: {}, skipped", key);
                return;
            }
            for (int i = 0; i < value.size(); i++) {
                list.set(i, list.getLong(i) + value.getLong(i));
            }
        });
        this.chunkCount += other.chunkCount;
        this.meta.addAll(other.meta);
        other.maxPositions.forEach((key, value) -> {
            if (!this.maxPositions.containsKey(key)) {
                this.maxPositions.put(key, value);
                return;
            }
            BlockPosSeedEntry entry = this.maxPositions.get(key);
            if (entry.y() < value.y()) {
                this.maxPositions.put(key, value);
            }
        });
        other.minPositions.forEach((key, value) -> {
            if (!this.minPositions.containsKey(key)) {
                this.minPositions.put(key, value);
                return;
            }
            BlockPosSeedEntry entry = this.minPositions.get(key);
            if (entry.y() > value.y()) {
                this.minPositions.put(key, value);
            }
        });
    }
}
