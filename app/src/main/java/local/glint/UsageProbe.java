package local.glint;

import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.*;

/**
 * One root shell per sample. Reads kernel counters and appends new LSPosed log lines only.
 * No dumpsys, no loop, no timer. Everything it reads is already maintained by the kernel.
 */
final class UsageProbe {
    /** LSPosed module log line. Groups: time, level, process, module package, message. */
    private static final Pattern LINE = Pattern.compile(
            "^\\[\\s*(\\S+)\\s+\\d+:\\s*\\d+:\\s*\\d+\\s+([IEW])/LSPosed\\w*\\s*\\]\\s*\\(([^)]*)\\)\\[([^,\\]]*)[^\\]]*\\]\\s*(.*)$");

    static String script(boolean packages, String logPath, long offset) {
        StringBuilder s = new StringBuilder();
        if (packages)
            s.append("awk '{print \"N \"$2\" \"$1}' /data/system/packages.list 2>/dev/null\n");
        s.append("awk '{gsub(\":\",\"\",$1);print \"C \"$1\" \"$2\" \"$3}' /proc/uid_cputime/show_uid_stat 2>/dev/null\n");
        s.append("awk '{print \"I \"$1\" \"$2\" \"$3\" \"$4\" \"$5\" \"$6\" \"$7\" \"$8\" \"$9\" \"$10}' /proc/uid_io/stats 2>/dev/null\n");
        s.append("ps -A -o USER,PID,NAME 2>/dev/null | awk -v hz=$(getconf CLK_TCK) '$1==\"root\" && $3 !~ /^\\[/ {")
                .append("f=\"/proc/\"$2\"/stat\"; if ((getline line < f) > 0) { sub(/^.*\\) /,\"\",line); n=split(line,a,\" \");")
                .append(" if (n>=13) printf \"P %s %s %d\\n\", $2, $3, int((a[12]+a[13])*1000/hz); } close(f); }'\n");
        s.append("for d in /data/adb/modules/*/; do [ -f \"$d/disable\" ] && continue; "
                + "i=${d%/}; echo \"M ${i##*/}\"; done\n");
        // Read with shell builtins rather than launching a process per sensor.
        s.append("for z in /sys/class/thermal/thermal_zone*; do read -r t < \"$z/type\" || continue; "
                + "case \"$t\" in cpu-[0-9]*|gpuss-*) read -r v < \"$z/temp\" && echo \"T $t $v\";; esac; done\n");
        s.append("F=$(ls -t /data/adb/lspd/log/modules_*.log 2>/dev/null | head -1)\n");
        s.append("if [ -n \"$F\" ]; then S=$(stat -c %s \"$F\" 2>/dev/null); echo \"F $F ${S:-0}\"; ");
        if (offset > 0) {
            s.append("if [ ").append(offset).append(" -le \"$S\" ]; then tail -c +").append(offset + 1)
                    .append(" \"$F\" | sed 's/^/R /'; else tail -c 20000 \"$F\" | sed 's/^/R /'; fi; ");
        } else {
            s.append("tail -c 20000 \"$F\" | sed 's/^/R /'; ");
        }
        s.append("fi\n");
        return s.toString();
    }

    /** Returns null when root is unavailable. Raw LSPosed lines arrive as R and leave as L. */
    static String run(boolean packages, String logPath, long offset) {
        Process p = null;
        try {
            p = new ProcessBuilder("su", "-c", script(packages, logPath, offset)).redirectErrorStream(true).start();
            // Drain the pipe while the child is writing, including bursts of module logs.
            final Process child=p;
            var result=new java.util.concurrent.FutureTask<byte[]>(()->{
                try(InputStream in=child.getInputStream()){return in.readNBytes(1024*1024);}
            });
            Thread reader=new Thread(result,"Glint snapshot");
            reader.setDaemon(true);reader.start();
            if (!p.waitFor(10, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return null;
            }
            if(p.exitValue()!=0)return null;
            String raw=new String(result.get(2,TimeUnit.SECONDS),java.nio.charset.StandardCharsets.UTF_8);
            if(!raw.contains("C 0 "))return null;
            StringBuilder out = new StringBuilder(raw.length());
            for (String line : raw.split("\n")) {
                if (line.startsWith("R ")) {
                    String l = lsp(line.substring(2));
                    if (l != null) out.append(l).append('\n');
                } else if (!line.isEmpty()) {
                    out.append(line).append('\n');
                }
            }
            return out.toString();
        } catch (IOException | InterruptedException | java.util.concurrent.TimeoutException | java.util.concurrent.ExecutionException e) {
            if (p != null) p.destroyForcibly();
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            return null;
        }
    }

    /** Keeps failures and hook outcomes, drops the rest of the framework chatter. */
    private static String lsp(String line) {
        Matcher m = LINE.matcher(line);
        if (!m.matches()) return null;
        String message = m.group(5);
        boolean keep = !"I".equals(m.group(2))
                || message.contains("READY") || message.contains("PARTIAL")
                || message.contains("missing=") || message.contains("hooks=");
        if (!keep) return null;
        return "L " + m.group(1) + " " + m.group(2) + " " + m.group(4) + " " + m.group(3) + " " + message;
    }
}
