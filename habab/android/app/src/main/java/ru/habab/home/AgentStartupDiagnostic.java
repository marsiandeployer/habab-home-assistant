package ru.habab.home;

import android.content.Context;
import java.io.File;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Owner-triggered, bounded startup errors only. Never opens conversation databases. */
final class AgentStartupDiagnostic {
    static String redact(String text, List<String> secrets) {
        for (String secret : secrets) if (secret != null && secret.length() >= 8) text = text.replace(secret, "[REDACTED]");
        return text.replaceAll("(?i)(Bearer\\s+)[A-Za-z0-9._~+/-]+", "$1[REDACTED]")
                .replaceAll("sk-[A-Za-z0-9_-]{12,}", "[REDACTED]")
                .replaceAll("AIza[A-Za-z0-9_-]{20,}", "[REDACTED]")
                .replaceAll("(?:bot)?[0-9]{6,}:[A-Za-z0-9_-]{20,}", "[REDACTED]");
    }

    private static void collectSecrets(Object value, List<String> secrets) {
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            java.util.Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String key = keys.next(); Object child = object.opt(key);
                if (child instanceof String && key.toLowerCase(java.util.Locale.ROOT).matches(".*(key|token|password|secret).*")) secrets.add((String) child);
                else collectSecrets(child, secrets);
            }
        } else if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            for (int i = 0; i < array.length(); i++) collectSecrets(array.opt(i), secrets);
        }
    }

    private static String binaryVersion(Context context, RuntimeStore store, List<String> secrets) {
        File scratch = null;
        Process process = null;
        try {
            scratch = Files.createTempDirectory(context.getCacheDir().toPath(), "agent-start-probe-").toFile();
            String nativeDir = context.getApplicationInfo().nativeLibraryDir;
            List<String> args = new ArrayList<>(Arrays.asList(nativeDir + "/libproot.so", "--kill-on-exit", "-0",
                    "-r", store.root().toString(), "-b", "/dev", "-b", "/proc", "-b", scratch + ":/tmp"));
            for (String path : new String[]{"/sys", "/system", "/vendor", "/apex"}) {
                if (new File(path).exists()) { args.add("-b"); args.add(path); }
            }
            args.addAll(Arrays.asList("-w", "/tmp", "/opt/habab-opencode/opencode", "--version"));
            ProcessBuilder builder = new ProcessBuilder(args);
            java.util.Map<String, String> env = builder.environment(); env.clear();
            env.put("LD_LIBRARY_PATH", nativeDir); env.put("PROOT_LOADER", nativeDir + "/libproot-loader.so");
            env.put("PROOT_TMP_DIR", scratch.toString()); env.put("PROOT_NO_SECCOMP", "1");
            env.put("HOME", "/tmp"); env.put("TMPDIR", "/tmp"); env.put("LANG", "C.UTF-8");
            env.put("PATH", "/usr/local/bin:/usr/bin:/bin"); env.put("OPENCODE_DISABLE_AUTOUPDATE", "true");
            env.put("XDG_CONFIG_HOME", "/tmp/config"); env.put("XDG_DATA_HOME", "/tmp/data");
            env.put("XDG_STATE_HOME", "/tmp/state"); env.put("XDG_CACHE_HOME", "/tmp/cache");
            File output = new File(scratch, "version.txt");
            builder.redirectErrorStream(true).redirectOutput(output);
            process = builder.start();
            boolean ended = process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS);
            if (!ended) { process.destroyForcibly(); process.waitFor(3, java.util.concurrent.TimeUnit.SECONDS); }
            String result = "binary_version_exit=" + (ended ? process.exitValue() : "timeout") + "\n";
            if (output.isFile()) try (RandomAccessFile input = new RandomAccessFile(output, "r")) {
                input.seek(Math.max(0, input.length() - 8192));
                byte[] bytes = new byte[(int) (input.length() - input.getFilePointer())]; input.readFully(bytes);
                result += redact(new String(bytes, StandardCharsets.UTF_8), secrets) + "\n";
            }
            return result;
        } catch (Exception error) { return "binary_version_probe_error=" + error.getClass().getSimpleName() + "\n"; }
        finally {
            if (process != null && process.isAlive()) process.destroyForcibly();
            if (scratch != null) try { ArchiveFiles.delete(scratch); } catch (Exception ignored) { }
        }
    }

    static void capture(Context context) {
        try {
            RuntimeStore store = new RuntimeStore(context);
            File root = new File(store.config(), ".habab-opencode");
            File logDirectory = new File(root, "data/opencode/log");
            File binary = new File(store.root(), "opt/habab-opencode/opencode");
            StringBuilder report = new StringBuilder("at=" + System.currentTimeMillis())
                    .append("\nagent_root_exists=").append(root.isDirectory())
                    .append("\nbinary_exists=").append(binary.isFile())
                    .append("\nbinary_executable=").append(binary.canExecute())
                    .append("\nlog_directory_exists=").append(logDirectory.isDirectory()).append('\n');
            List<String> secrets = new ArrayList<>();
            File entries = new File(store.config(), ".storage/core.config_entries");
            if (entries.isFile() && entries.length() <= 2 * 1024 * 1024) {
                // If known secrets cannot be read, do not export arbitrary log content.
                collectSecrets(new JSONObject(new String(Files.readAllBytes(entries.toPath()), StandardCharsets.UTF_8)), secrets);
            } else throw new java.io.IOException("secret_redaction_source_unavailable");
            File[] logs = logDirectory.listFiles(file -> file.isFile() && file.getName().endsWith(".log"));
            if (logs != null) {
                Arrays.sort(logs, Comparator.comparingLong(File::lastModified).reversed());
                report.append("log_files=").append(logs.length).append('\n');
                for (int i = 0; i < Math.min(2, logs.length); i++) {
                    File file = logs[i];
                    report.append("log_at=").append(file.lastModified()).append(" bytes=").append(file.length()).append('\n');
                    try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
                        input.seek(Math.max(0, input.length() - 32768));
                        byte[] bytes = new byte[(int) (input.length() - input.getFilePointer())]; input.readFully(bytes);
                        int count = 0;
                        for (String line : new String(bytes, StandardCharsets.UTF_8).split("\\R")) {
                            if (!line.contains("ERROR") && !line.contains("error=") && !line.contains("\"level\":\"error\"")) continue;
                            if (++count > 20) break;
                            String safe = redact(line, secrets);
                            report.append(safe.substring(0, Math.min(2000, safe.length()))).append('\n');
                        }
                    }
                }
            }
            report.append(binaryVersion(context, store, secrets));
            File external = context.getExternalFilesDir(null);
            if (external != null) VoiceStatusFile.write(new File(external, "agent-startup-diagnostics.txt").toPath(), report.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { /* A failed diagnostic must never restart or modify the runtime. */ }
    }
}
