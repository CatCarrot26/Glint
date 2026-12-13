package local.glint;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Count an AOD snapshot, never callback invocations. Ignore summaries when children exist. */
final class BadgeTally {
    private final Set<String> seen = new HashSet<>();
    private final Map<String,Integer> children = new HashMap<>(), summaries = new HashMap<>();
    private static int plus(int a,int b){return Math.min(100,a+b);}
    void add(String app,String key,int value,boolean summary) {
        if(key!=null&&!seen.add(key))return;
        int n=Math.max(1,Math.min(100,value));
        (summary?summaries:children).merge(app,n,BadgeTally::plus);
    }
    int count(String app){return children.getOrDefault(app,summaries.getOrDefault(app,0));}
}
