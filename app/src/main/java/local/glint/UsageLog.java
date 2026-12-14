package local.glint;

import android.content.Context;
import android.os.SystemClock;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.Executors;

/**
 * Extended diagnostics log. Runs only at moments PowerLog already samples, on its own switch.
 * Every row is an interval delta, so a dropped sample never inflates the next one.
 */
final class UsageLog {
    static final int MAX = 512 * 1024;
    static final java.util.concurrent.ExecutorService writer = Executors.newSingleThreadExecutor();
    static volatile String error = "";
    static volatile long generation;
    private static UsageDelta last;
    private static String logPath = "";
    private static long logOffset;
    private static long lastRequest=-1;

    static boolean enabled(Context c) {
        return c.getSharedPreferences("power_log", 0).getBoolean("diag", false);
    }

    static void setEnabled(Context c, boolean on) {
        c.getSharedPreferences("power_log", 0).edit().putBoolean("diag", on).apply();
        if (!on) {
            last = null;
            logPath = "";
            logOffset = 0;
            lastRequest=-1;generation++;
        }
    }

    static void sample(Context c, String event) {
        if (!enabled(c)) return;
        long nowMs=SystemClock.elapsedRealtime();
        boolean first="start".equals(event)||"trial".equals(event);
        boolean end="pause".equals(event)||"trial_end".equals(event)||"off".equals(event);
        if(!first&&!end&&lastRequest>=0 && nowMs-lastRequest<180000)return;
        if(end&&lastRequest>=0 && nowMs-lastRequest<15000){lastRequest=-1;return;}
        lastRequest=end?-1:nowMs;
        Context app = c.getApplicationContext();
        long epoch = generation;
        writer.execute(() -> {
            if (epoch != generation) return;
            long begin = SystemClock.elapsedRealtime();
            if(first)last=null;
            String output = UsageProbe.run(true, logPath, logOffset);
            if (output == null) {
                error = "扩展排查无法读取 root 数据";
                return;
            }
            if(epoch!=generation)return;
            for (String line : output.split("\n")) {
                if (line.startsWith("F ")) {
                    String[] a = line.split(" ");
                    if (a.length >= 3) {
                        long size = Long.parseLong(a[2]);
                        if (!a[1].equals(logPath) || size < logOffset) logPath = a[1];
                        logOffset = size;
                    }
                }
            }
            UsageDelta now = new UsageDelta(SystemClock.elapsedRealtime(), output);
            String rows = now.rows(last, OffsetDateTime.now().withNano(0).toString(), event,
                    SystemClock.elapsedRealtime() - begin);
            last = now;
            try {
                append(app, epoch, rows);
                error = "";
            } catch (IOException e) {
                error = "扩展排查写入失败，请检查存储空间";
            }
        });
    }

    static File file(Context c, boolean previous) {
        return new File(c.getFilesDir(), previous ? "usage-prev.csv" : "usage.csv");
    }

    static synchronized void append(Context c, long epoch, String line) throws IOException {
        if (epoch != generation) return;
        File f = file(c, false);
        if (f.length() >= MAX && !f.renameTo(file(c, true))) throw new IOException("rotate");
        boolean fresh = f.length() == 0;
        try (FileOutputStream stream = new FileOutputStream(f, true)) {
            stream.write(((fresh ? UsageDelta.HEADER + "\n" : "") + line).getBytes(StandardCharsets.UTF_8));
        }
    }

    static synchronized String read(Context c) throws IOException {
        StringBuilder b = new StringBuilder(UsageDelta.HEADER).append('\n');
        for (boolean previous : new boolean[]{true, false}) {
            File f = file(c, previous);
            if (f.isFile()) try (BufferedReader in = new BufferedReader(new FileReader(f))) {
                in.readLine();
                String line;
                while ((line = in.readLine()) != null) b.append(line).append('\n');
            }
        }
        return b.toString();
    }

    static synchronized boolean clear(Context c) {
        generation++;
        last = null;
        boolean ok = true;
        for (boolean previous : new boolean[]{true, false}) {
            File f = file(c, previous);
            if (f.exists() && !f.delete()) ok = false;
        }
        return ok;
    }

    static boolean hasData(Context c) {
        return file(c, false).length() > 0 || file(c, true).length() > 0;
    }
}
