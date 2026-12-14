package local.glint;

import java.util.*;

/** Kernel UID counters are cumulative across app exits. Never attribute shared UIDs to one package. */
final class UsageDelta {
    static final String HEADER="time,elapsed_ms,window_ms,event,category,uid_or_pid,name,cpu_ms,read_bytes,write_bytes,host,errors,log_time,cpu_peak_C,gpu_peak_C,snapshot_ms";
    static final class Item {
        long cpu=-1,read=-1,write=-1;
        String name="";
    }
    final Map<String,Item> items=new HashMap<>();
    final Map<Integer,String> packages=new HashMap<>();
    final Set<String> modules=new TreeSet<>(), errors=new LinkedHashSet<>();
    final Set<String> observed=new TreeSet<>();
    final long time;
    int cpuTemp,gpuTemp;
    static String safe(String s){
        StringBuilder b=new StringBuilder();
        for(int i=0;i<s.length()&&b.length()<120;i++){
            char c=s.charAt(i);
            if(Character.isLetterOrDigit(c)||c=='_'||c=='.'||c==':'||c=='+'||c=='-')b.append(c);
            else if(b.length()>0&&b.charAt(b.length()-1)!='_')b.append('_');
        }
        return b.length()==0?"unknown":b.toString();
    }
    UsageDelta(long t,String output){
        time=t;
        for(String line:output.split("\\n")){
            String[] a=line.split(" ");
            if(a.length<2)continue;
            try{
                switch(a[0]){
                    case "N" -> packages.merge(Integer.parseInt(a[1]),safe(a[2]),(x,y)->"shared_uid");
                    case "C" -> items.computeIfAbsent(a[1],k->new Item()).cpu=(Long.parseLong(a[2])+Long.parseLong(a[3]))/1000;
                    case "I" -> {
                        // /proc/uid_io/stats: uid rchar wchar read_bytes write_bytes rchar2 wchar2 read_bytes2 write_bytes2 ...
                        // Two accounting paths (block device and fuse overlay) are disjoint, so add them.
                        Item v=items.computeIfAbsent(a[1],k->new Item());
                        v.read=Long.parseLong(a[4])+Long.parseLong(a[8]);
                        v.write=Long.parseLong(a[5])+Long.parseLong(a[9]);
                    }
                    case "P" -> {
                        Item v=new Item();v.name=safe(a[2]);
                        v.cpu=Long.parseLong(a[3]);
                        items.put("p"+a[1],v);
                    }
                    case "M" -> modules.add(safe(a[1]));
                    case "L" -> {
                        if(!a[1].matches("[0-9T:.-]+"))break;
                        String pair=safe(a[3])+","+safe(a[4]);
                        observed.add(pair);
                        if(a[2].equals("E"))errors.add(pair+","+a[1]+","+safe(a[5]));
                    }
                    case "T" -> {
                        int n=Integer.parseInt(a[2]);
                        if(n<=0||n>130000)break;
                        if(a[1].startsWith("cpu-"))cpuTemp=Math.max(cpuTemp,n);
                        if(a[1].startsWith("gpuss-"))gpuTemp=Math.max(gpuTemp,n);
                    }
                }
            }catch(NumberFormatException|IndexOutOfBoundsException ignored){}
        }
        for(var e:items.entrySet())if(!e.getKey().startsWith("p")){
            int uid=Integer.parseInt(e.getKey());
            e.getValue().name=switch(uid){
                case 0 -> "root_total";case 1000 -> "system_shared";case 2000 -> "shell";
                default -> packages.getOrDefault(uid%100000,"uid_"+uid);
            };
        }
    }
    static long delta(long a,long b){return a>=b&&b>=0?a-b:-1;}
    static String val(long n){return n<0?"":Long.toString(n);}
    static String temp(int n){return n==0?"":Double.toString(n/1000.0);}
    String rows(UsageDelta prev,String stamp,String event,long cost){
        long dt=prev==null?0:time-prev.time;
        String prefix=stamp+","+time+","+dt+","+event+",";
        StringBuilder b=new StringBuilder(prefix).append("sample,,,,,,,,,").append(temp(cpuTemp)).append(',').append(temp(gpuTemp)).append(',').append(cost).append('\n');
        if(prev==null||!modules.equals(prev.modules))
            for(String m:modules)b.append(prefix).append("root_module,,").append(m).append(",,,,,,,,,\n");
        for(String pair:observed)if(prev==null||!prev.observed.contains(pair)){
            String[] p=pair.split(",");
            b.append(prefix).append("lsp_seen,,").append(p[0]).append(",,,,").append(p[1]).append(",,,,,\n");
        }
        if(prev==null||dt<=0)return b.toString();
        Map<String,Item> diff=new HashMap<>();
        for(var e:items.entrySet()){
            Item now=e.getValue(),old=prev.items.get(e.getKey());
            if(old==null||!old.name.equals(now.name))continue;
            Item d=new Item();d.name=now.name;
            d.cpu=delta(now.cpu,old.cpu);d.read=delta(now.read,old.read);d.write=delta(now.write,old.write);
            diff.put(e.getKey(),d);
        }
        Set<String> picks=new LinkedHashSet<>();
        for(int i=0;i<3;i++){
            final int k=i;
            java.util.function.ToLongFunction<String> score=id->{
                Item d=diff.get(id);
                return k==0?d.cpu:k==1?Math.max(0,d.read)+Math.max(0,d.write):id.startsWith("p")?d.cpu:0;
            };
            diff.keySet().stream().filter(id->(k==2)==id.startsWith("p")&&score.applyAsLong(id)>0)
                .sorted(Comparator.comparingLong(score).reversed().thenComparing(id->id)).limit(k==0?8:5).forEach(picks::add);
        }
        for(var e:diff.entrySet())if(e.getValue().name.matches("lspd|ksud|system_server|com.android.systemui|local.glint|dev.easydl.clipboard|zn-daemon")) picks.add(e.getKey());
        for(String key:picks){
            Item d=diff.get(key);
            b.append(prefix).append(key.startsWith("p")?"process,":"uid,").append(key).append(',').append(d.name).append(',')
              .append(val(d.cpu)).append(',').append(val(d.read)).append(',').append(val(d.write)).append(",,,,,,\n");
        }
        Map<String,Integer> count=new TreeMap<>();Map<String,String> latest=new HashMap<>();
        for(String error:errors)if(!prev.errors.contains(error)){
            String[] p=error.split(",");String pair=p[0]+","+p[1];
            count.merge(pair,1,Integer::sum);latest.put(pair,p[2]);
        }
        count.forEach((pair,n)->{
            String[] p=pair.split(",");
            b.append(prefix).append("lsp_error,,").append(p[0]).append(",,,,").append(p[1]).append(',').append(n).append(',').append(latest.get(pair)).append(",,,\n");
        });
        return b.toString();
    }
}
