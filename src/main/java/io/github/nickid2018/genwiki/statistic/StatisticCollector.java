package io.github.nickid2018.genwiki.statistic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.internal.Streams;
import com.google.gson.stream.JsonWriter;
import io.github.nickid2018.genwiki.util.LanguageUtils;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.StringWriter;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
public class StatisticCollector {

    private final Map<String, StatisticData> lastSavedData = new HashMap<>();

    public void pushNewData(String name, List<File> dirs) {
        List<JsonObject> data = dirs
            .stream().map(dir -> new File(dir, name + "_count.json"))
            .filter(File::exists)
            .map(LanguageUtils.exceptionOrElse(
                file -> JsonParser.parseReader(new FileReader(file)),
                (file, e) -> {
                    log.warn("Cannot read {}", file, e);
                    return null;
                }
            ))
            .filter(Objects::nonNull)
            .map(JsonElement::getAsJsonObject)
            .toList();
        List<JsonObject> metadata = new ArrayList<>();

        long totalChunkCount = data.stream().map(o -> o.get("chunkCount")).mapToLong(JsonElement::getAsLong).sum();
        Set<Long> minHeightSet = data
            .stream()
            .map(o -> o.get("minHeight"))
            .map(JsonElement::getAsLong)
            .collect(Collectors.toSet());
        Set<Long> maxHeightSet = data
            .stream()
            .map(o -> o.get("maxHeight"))
            .map(JsonElement::getAsLong)
            .collect(Collectors.toSet());

        if (minHeightSet.size() != 1 || maxHeightSet.size() != 1) {
            log.error("Height data mismatches!");
            return;
        }
        long minHeight = minHeightSet.stream().findFirst().orElse(0L);
        long maxHeight = maxHeightSet.stream().findFirst().orElse(0L);

        String dataName = name.replaceAll(".+_(.+)", "$1");
        Object2ObjectMap<String, LongList> counter = new Object2ObjectOpenHashMap<>();
        data.stream()
            .map(o -> o.getAsJsonObject(dataName))
            .map(JsonObject::entrySet)
            .forEach(entries -> entries.forEach(entry -> {
                LongList list = counter.computeIfAbsent(entry.getKey(), s -> new LongArrayList());
                JsonArray array = entry.getValue().getAsJsonArray();
                if (list.isEmpty()) {
                    array.forEach(e -> list.add(e.getAsLong()));
                } else {
                    if (list.size() != array.size()) {
                        log.warn("Length mismatch!");
                    } else {
                        for (int i = 0; i < list.size(); i++) {
                            list.set(i, array.get(i).getAsLong() + list.getLong(i));
                        }
                    }
                }
            }));

        Map<String, Optional<BlockPosSeedEntry>> maxPositionSet = data
            .stream()
            .flatMap(obj -> obj
                .getAsJsonObject("maxPosition")
                .entrySet()
                .stream()
                .map(entry -> {
                    JsonArray pos = entry.getValue().getAsJsonArray();
                    return new ObjectObjectImmutablePair<>(
                        entry.getKey(),
                        new BlockPosSeedEntry(
                            pos.get(0).getAsInt(),
                            pos.get(1).getAsInt(),
                            pos.get(2).getAsInt(),
                            obj.get("worldSeed").getAsLong()
                        )
                    );
                }))
            .collect(Collectors.groupingBy(
                ObjectObjectImmutablePair::left,
                TreeMap::new,
                Collectors.mapping(
                    ObjectObjectImmutablePair::right,
                    Collectors.maxBy(Comparator.comparingInt(BlockPosSeedEntry::y))
                )
            ));

        Map<String, Optional<BlockPosSeedEntry>> minPositionSet = data
            .stream()
            .flatMap(obj -> obj
                .getAsJsonObject("minPosition")
                .entrySet()
                .stream()
                .map(entry -> {
                    JsonArray pos = entry.getValue().getAsJsonArray();
                    return new ObjectObjectImmutablePair<>(
                        entry.getKey(),
                        new BlockPosSeedEntry(
                            pos.get(0).getAsInt(),
                            pos.get(1).getAsInt(),
                            pos.get(2).getAsInt(),
                            obj.get("worldSeed").getAsLong()
                        )
                    );
                }))
            .collect(Collectors.groupingBy(
                ObjectObjectImmutablePair::left,
                TreeMap::new,
                Collectors.mapping(
                    ObjectObjectImmutablePair::right,
                    Collectors.minBy(Comparator.comparingInt(BlockPosSeedEntry::y))
                )
            ));

        data.forEach(o -> {
            o.remove(dataName);
            o.remove("minHeight");
            o.remove("maxHeight");
            o.remove("maxPosition");
            o.remove("minPosition");
            metadata.add(o);
        });

        StatisticData statisticData = new StatisticData();
        statisticData.chunkCount = totalChunkCount;
        statisticData.minHeight = minHeight;
        statisticData.maxHeight = maxHeight;
        statisticData.counts = counter;
        statisticData.meta = metadata;
        maxPositionSet.forEach((key, value) -> value.ifPresent(e -> statisticData.maxPositions.put(key, e)));
        minPositionSet.forEach((key, value) -> value.ifPresent(e -> statisticData.minPositions.put(key, e)));
        if (lastSavedData.containsKey(name)) {
            lastSavedData.get(name).mergeFrom(statisticData);
        } else {
            lastSavedData.put(name, statisticData);
        }
    }

    public void writeToFile(File file) {
        lastSavedData.forEach((name, data) -> writeToFile0(name, data, new File(file, name + "_count.json")));
    }

    private void writeToFile0(String name, StatisticData data, File file) {
        try {
            long totalChunkCount = data.chunkCount;
            long minHeight = data.minHeight;
            long maxHeight = data.maxHeight;

            String maxPositionStr = data
                .maxPositions
                .entrySet()
                .stream()
                .map(en -> "    \"" + en.getKey() + "\": \"" + en.getValue() + "\"")
                .collect(Collectors.joining(",\n"));
            String minPositionStr = data
                .minPositions
                .entrySet()
                .stream()
                .map(en -> "    \"" + en.getKey() + "\": \"" + en.getValue() + "\"")
                .collect(Collectors.joining(",\n"));

            JsonArray metadata = new JsonArray();
            data.meta.forEach(metadata::add);

            StringWriter sw = new StringWriter();
            JsonWriter jw = new JsonWriter(sw);
            jw.setIndent("  ");
            Streams.write(metadata, jw);
            String metadataJson = Arrays
                .stream(sw.toString().split("\n"))
                .skip(1)
                .map(s -> "  " + s)
                .collect(Collectors.joining("\n"));
            String countsJson = data
                .counts
                .entrySet()
                .stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> "    \"%s\": [%s]"
                    .formatted(
                        entry.getKey(),
                        entry
                            .getValue()
                            .longStream()
                            .mapToObj(Long::toString)
                            .collect(Collectors.joining(", "))
                    )
                ).collect(Collectors.joining(",\n"));
            String output = """
                            {
                              "chunkCount": %d,
                              "minHeight": %d,
                              "maxHeight": %d,
                              "metadata": [
                            %s,
                              "maxPosition": {
                            %s
                              },
                              "minPosition": {
                            %s
                              },
                              "%s": {
                            %s
                              }
                            }
                            """.formatted(
                totalChunkCount,
                minHeight,
                maxHeight,
                metadataJson,
                maxPositionStr,
                minPositionStr,
                name,
                countsJson
            );
            try (FileWriter writer = new FileWriter(file)) {
                writer.write(output);
            }
        } catch (Exception e) {
            log.error("Cannot collect files", e);
        }
    }
}
