package local.glint;

import java.util.*;

// Main thread only. Never schedule a timer to replay an event rejected during cooldown.
final class Relay {
    final LinkedHashSet<String> waiting = new LinkedHashSet<>();
    final Map<String,Long> until = new HashMap<>();
    String active;
    void offer(String key,long now) {
        until.values().removeIf(v -> v <= now);
        if (!until.containsKey(key) && waiting.size()<32) waiting.add(key);
    }
    String next() { return waiting.isEmpty()?null:waiting.iterator().next(); }
    void started(String key,long now,long ms,long extra) {
        waiting.remove(key);
        active=key;
        until.put(key,now+ms+Math.max(0L,extra));
    }
    void clear(){active=null;waiting.clear();until.clear();}
}
