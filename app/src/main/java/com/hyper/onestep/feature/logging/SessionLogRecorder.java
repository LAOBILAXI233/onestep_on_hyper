package com.hyper.onestep.feature.logging;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;

import androidx.annotation.RequiresApi;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class SessionLogRecorder {
    private static final String TAG = "VanStep";
    private static final String LOG_DIRECTORY_NAME = "session_logs";
    private static final int COMPAT_EXPORT_LIMIT_BYTES = 512 * 1024;
    private static final int CAPTURE_SEGMENT_BYTES = 512 * 1024;
    private static final String RECORDED_PREFIX = "recorded-session-";
    private static final long RECENT_RECORDING_MS = TimeUnit.DAYS.toMillis(1);
    private static final int KEEP_RECORDINGS = 3;
    private static volatile SessionLogRecorder activeRecording;
    private static final long COMPAT_SNAPSHOT_TIMEOUT_SECONDS = 3L;

    private static final List<String> LOGCAT_PREFIX_ARGUMENTS = Arrays.asList(
            "-b", "main",
            "-b", "system",
            "-b", "crash",
            "-v", "threadtime"
    );
    private static final List<String> LOGCAT_FILTER_ARGUMENTS =
            List.of("-s", WorkspaceDiagnostics.TAG + ":I");

    private final Context context;
    private final Object stateLock = new Object();
    private final ExecutorService exportExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "OneStep-LogExport");
        thread.setDaemon(true);
        return thread;
    });

    private File sessionFile;
    private Process captureProcess;
    private Thread captureOutputThread;
    private long sessionStartedAtMillis;
    private boolean started;
    private volatile boolean closed;
    private boolean exportInProgress;

    public SessionLogRecorder(Context context) {
        this.context = context.getApplicationContext();
    }

    public void start() {
        synchronized (stateLock) {
            if (started || closed) {
                return;
            }
            prepareSessionLocked(true);
            startCaptureLocked(sessionStartedAtMillis);
            started = true;
            activeRecording = this;
        }
    }

    private void prepareSessionLocked(boolean recording) {
        sessionStartedAtMillis = System.currentTimeMillis();
        File logDirectory = new File(context.getCacheDir(), LOG_DIRECTORY_NAME);
        if (!logDirectory.exists() && !logDirectory.mkdirs()) {
            Log.w(TAG, "Unable to create session log directory: " + logDirectory);
        }
        if (recording) pruneRecordings(logDirectory);
        String prefix = recording ? RECORDED_PREFIX : "snapshot-";
        sessionFile = new File(logDirectory, prefix + UUID.randomUUID() + ".txt");
        appendMarkerLocked(buildSessionHeader());
    }

    public boolean export(String diagnosticSummary, ExportCallback callback) {
        long exportRequestedAtMillis;
        boolean recorded;
        synchronized (stateLock) {
            if (closed || exportInProgress) return false;
            recorded = started;
            exportInProgress = true;
            exportRequestedAtMillis = System.currentTimeMillis();
            if (captureProcess != null) {
                captureProcess.destroy();
            }
        }

        try {
            exportExecutor.execute(() -> {
                ExportResult result;
                try {
                    synchronized (stateLock) {
                        if (sessionFile == null) prepareSessionLocked(false);
                        stopCaptureLocked();
                        appendMarkerLocked("\nexported_at="
                                + formatReadableTimestamp(exportRequestedAtMillis) + "\n");
                        result = exportToDownloadsLocked(exportRequestedAtMillis, diagnosticSummary, recorded);
                        if (!closed && recorded) {
                            startCaptureLocked(System.currentTimeMillis());
                        }
                        exportInProgress = false;
                    }
                } catch (RuntimeException error) {
                    Log.e(TAG, "Unexpected session log export failure", error);
                    synchronized (stateLock) {
                        exportInProgress = false;
                    }
                    result = ExportResult.failure(error.getMessage());
                }
                if (callback != null) {
                    callback.onComplete(result);
                }
            });
        } catch (RuntimeException error) {
            synchronized (stateLock) {
                exportInProgress = false;
            }
            Log.e(TAG, "Unable to schedule session log export", error);
            return false;
        }
        return true;
    }

    public static boolean exportSnapshot(Context context, String diagnosticSummary, ExportCallback callback) {
        SessionLogRecorder active = activeRecording;
        if (active != null && !active.closed) return active.export(diagnosticSummary, callback);
        SessionLogRecorder recorder = new SessionLogRecorder(context);
        boolean accepted = recorder.export(diagnosticSummary, result -> {
            recorder.close();
            if (callback != null) callback.onComplete(result);
        });
        if (!accepted) recorder.close();
        return accepted;
    }

    public void close() {
        synchronized (stateLock) {
            if (closed) {
                return;
            }
            closed = true;
            if (activeRecording == this) activeRecording = null;
            stopCaptureLocked();
            appendMarkerLocked("\nsession_ended_at="
                    + formatReadableTimestamp(System.currentTimeMillis()) + "\n");
            if (!started && sessionFile != null && !sessionFile.delete()) {
                Log.w(TAG, "Cannot remove one-shot diagnostic log");
            }
        }
        exportExecutor.shutdownNow();
    }

    private void startCaptureLocked(long captureFromMillis) {
        if (sessionFile == null || closed) {
            return;
        }
        List<String> logcatArguments = createLogcatArguments(captureFromMillis);
        boolean useRoot = !canReadSystemLogs();
        appendMarkerLocked("log_capture_requested_access=" + (useRoot ? "su" : "read_logs") + "\n");
        ProcessBuilder processBuilder = logcat(logcatArguments, useRoot);
        try {
            captureProcess = processBuilder.start();
            startOutputPumpLocked(captureProcess);
            Log.i(TAG, "Session log capture started; fullReadLogs="
                    + canReadSystemLogs());
        } catch (IOException | SecurityException primaryError) {
            Log.w(TAG, "Primary session log capture failed, using app-visible logcat", primaryError);
            appendMarkerLocked("log_capture_fallback=app_visible\n");
            ProcessBuilder fallbackBuilder = logcat(logcatArguments, false);
            try {
                captureProcess = fallbackBuilder.start();
                startOutputPumpLocked(captureProcess);
            } catch (IOException | SecurityException fallbackError) {
                captureProcess = null;
                appendMarkerLocked("log_capture_error=" + fallbackError + "\n");
                Log.e(TAG, "Unable to start session log capture", fallbackError);
            }
        }
    }

    private List<String> createLogcatArguments(long captureFromMillis) {
        List<String> arguments = new ArrayList<>(LOGCAT_PREFIX_ARGUMENTS);
        arguments.add("-T");
        arguments.add(new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
                .format(new Date(captureFromMillis)));
        arguments.addAll(LOGCAT_FILTER_ARGUMENTS);
        return arguments;
    }

    private boolean canReadSystemLogs() {
        return context.checkSelfPermission(Manifest.permission.READ_LOGS) == PackageManager.PERMISSION_GRANTED;
    }

    private ProcessBuilder logcat(List<String> arguments, boolean root) {
        if (root) {
            return new ProcessBuilder("su", "-c", buildRootLogcatCommand(arguments)).redirectErrorStream(true);
        }
        List<String> command = new ArrayList<>();
        command.add("/system/bin/logcat");
        command.addAll(arguments);
        return new ProcessBuilder(command).redirectErrorStream(true);
    }

    private String buildRootLogcatCommand(List<String> logcatArguments) {
        StringBuilder command = new StringBuilder("exec /system/bin/logcat");
        for (String argument : logcatArguments) {
            command.append(' ').append(shellQuote(argument));
        }
        return command.toString();
    }

    private String shellQuote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private void startOutputPumpLocked(Process process) {
        File outputFile = sessionFile;
        Thread outputThread = new Thread(() -> {
            try (BufferedReader input = new BufferedReader(new InputStreamReader(
                    process.getInputStream(), StandardCharsets.UTF_8))) {
                pumpCompatibilityEvents(outputFile, input);
            } catch (IOException error) {
                if (!closed) {
                    Log.w(TAG, "Session log output pump stopped unexpectedly", error);
                }
            }
        }, "OneStep-LogCapture");
        outputThread.setDaemon(true);
        captureOutputThread = outputThread;
        outputThread.start();
    }

    private void pumpCompatibilityEvents(File active, BufferedReader input) throws IOException {
        FileOutputStream output = new FileOutputStream(active, true);
        try {
            long size = active.length();
            String line;
            while ((line = input.readLine()) != null) {
                if (!line.contains(" " + WorkspaceDiagnostics.TAG + ": event=")) continue;
                byte[] bytes = (line + "\n").getBytes(StandardCharsets.UTF_8);
                if (bytes.length > CAPTURE_SEGMENT_BYTES) continue;
                if (size + bytes.length > CAPTURE_SEGMENT_BYTES) {
                    output.close();
                    File previous = previousSegment(active);
                    if ((previous.exists() && !previous.delete()) || !active.renameTo(previous)) {
                        throw new IOException("Cannot rotate compatibility recording");
                    }
                    output = new FileOutputStream(active);
                    size = 0;
                }
                output.write(bytes);
                size += bytes.length;
            }
        } finally {
            output.close();
        }
    }

    private static File previousSegment(File file) {
        return new File(file.getParentFile(), file.getName() + ".previous");
    }

    private static File[] recordings(File directory) {
        if (directory == null) return new File[0];
        File[] files = directory.listFiles((dir, name) -> name.startsWith(RECORDED_PREFIX)
                && name.endsWith(".txt"));
        if (files == null) return new File[0];
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return files;
    }

    private static File recentRecording(File directory) {
        File[] files = recordings(directory);
        return files.length != 0 && System.currentTimeMillis() - files[0].lastModified() <= RECENT_RECORDING_MS
                ? files[0] : null;
    }

    private static void pruneRecordings(File directory) {
        File[] files = recordings(directory);
        for (int i = 0; i < files.length; i++) {
            if (i < KEEP_RECORDINGS - 1
                    && System.currentTimeMillis() - files[i].lastModified() <= RECENT_RECORDING_MS) continue;
            if (!files[i].delete()) Log.w(TAG, "Cannot prune old compatibility recording");
            File previous = previousSegment(files[i]);
            if (previous.exists() && !previous.delete()) Log.w(TAG, "Cannot prune old compatibility segment");
        }
    }

    private void stopCaptureLocked() {
        Process process = captureProcess;
        Thread outputThread = captureOutputThread;
        captureProcess = null;
        captureOutputThread = null;
        if (process == null) {
            return;
        }
        process.destroy();
        long deadlineNanos = System.nanoTime() + 750_000_000L;
        while (System.nanoTime() < deadlineNanos) {
            try {
                process.exitValue();
                break;
            } catch (IllegalThreadStateException stillRunning) {
                try {
                    Thread.sleep(25L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
        if (outputThread != null) {
            try {
                outputThread.join(750L);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private ExportResult exportToDownloadsLocked(long exportedAtMillis, String diagnosticSummary, boolean recorded) {
        String fileName = createExportFileName(exportedAtMillis);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return exportWithMediaStore(fileName, diagnosticSummary, recorded);
        }
        return exportToLegacyDownloads(fileName, diagnosticSummary, recorded);
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private ExportResult exportWithMediaStore(String fileName, String diagnosticSummary, boolean recorded) {
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/");
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);

        Uri outputUri = null;
        try {
            outputUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (outputUri == null) {
                return ExportResult.failure("无法创建下载文件");
            }
            try (OutputStream outputStream = resolver.openOutputStream(outputUri, "w")) {
                if (outputStream == null) {
                    throw new IOException("ContentResolver returned a null output stream");
                }
                copySessionLog(outputStream, diagnosticSummary, recorded);
            }
            ContentValues completedValues = new ContentValues();
            completedValues.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(outputUri, completedValues, null, null);
            return ExportResult.success(fileName);
        } catch (Exception error) {
            if (outputUri != null) {
                try {
                    resolver.delete(outputUri, null, null);
                } catch (RuntimeException cleanupError) {
                    Log.w(TAG, "Unable to remove incomplete session log export", cleanupError);
                }
            }
            Log.e(TAG, "Failed to export session log with MediaStore", error);
            return ExportResult.failure(error.getMessage());
        }
    }

    @SuppressWarnings("deprecation")
    private ExportResult exportToLegacyDownloads(String fileName, String diagnosticSummary, boolean recorded) {
        if (context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            return ExportResult.failure("未获得存储权限");
        }
        File downloadDirectory = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS);
        if (!downloadDirectory.exists() && !downloadDirectory.mkdirs()) {
            return ExportResult.failure("无法创建 Download 目录");
        }
        File destination = new File(downloadDirectory, fileName);
        try (OutputStream outputStream = new FileOutputStream(destination)) {
            copySessionLog(outputStream, diagnosticSummary, recorded);
            return ExportResult.success(fileName);
        } catch (Exception error) {
            Log.e(TAG, "Failed to export session log to legacy Downloads", error);
            return ExportResult.failure(error.getMessage());
        }
    }

    private void copySessionLog(OutputStream outputStream, String diagnostics, boolean recorded) throws IOException {
        outputStream.write((buildSessionHeader() + "capture=" + (recorded ? "recording" : "snapshot") + "\n")
                .getBytes(StandardCharsets.UTF_8));
        if (diagnostics != null && !diagnostics.isEmpty()) {
            outputStream.write(("\n--- Device and hook diagnostics ---\n" + diagnostics + "\n")
                    .getBytes(StandardCharsets.UTF_8));
        }
        String repair = WorkspaceDiagnostics.compatibilityReport(context);
        if (!repair.isEmpty()) {
            outputStream.write(("\n--- Experimental compatibility repair ---\n" + repair + "\n")
                    .getBytes(StandardCharsets.UTF_8));
        }
        String trials = HookTrialProfiles.report(context);
        if (!trials.isEmpty()) {
            outputStream.write(("\n--- Hook compatibility trials ---\n" + trials + "\n")
                    .getBytes(StandardCharsets.UTF_8));
        }
        File recording = recorded ? sessionFile : recentRecording(sessionFile.getParentFile());
        if (recording != null) {
            outputStream.write(("\n--- Recorded compatibility timeline ---\n"
                    + "recording=" + (recorded ? "active" : "recent_opt_in")
                    + " recorded_until=" + formatReadableTimestamp(recording.lastModified()) + "\n")
                    .getBytes(StandardCharsets.UTF_8));
            File previous = previousSegment(recording);
            if (previous.isFile()) copyCompatibilityTail(previous, outputStream);
            if (recording.isFile()) copyCompatibilityTail(recording, outputStream);
        }
        copyAppLogs(outputStream);
        copyRecentCompatibilityEvents(outputStream, recorded);
        outputStream.flush();
    }

    private void copyAppLogs(OutputStream output) throws IOException {
        output.write("\n--- App-visible logcat ---\n".getBytes(StandardCharsets.UTF_8));
        File snapshot = null;
        try {
            snapshot = File.createTempFile("vanstep-app-", ".log", context.getCacheDir());
            List<String> arguments = new ArrayList<>(LOGCAT_PREFIX_ARGUMENTS);
            arguments.addAll(List.of("--pid=" + android.os.Process.myPid(), "-d", "-t", "1500",
                    "-s", WorkspaceDiagnostics.TAG + ":I"));
            String status = dumpLog(snapshot, arguments, false, false);
            output.write(("app_snapshot=" + status + "\n").getBytes(StandardCharsets.UTF_8));
            if ("ok".equals(status)) copyCompatibilityTail(snapshot, output);
        } catch (IOException | SecurityException unavailable) {
            output.write("app_snapshot=unavailable\n".getBytes(StandardCharsets.UTF_8));
        } finally {
            if (snapshot != null && !snapshot.delete()) Log.w(TAG, "Cannot remove app log snapshot");
        }
    }

    private void copyRecentCompatibilityEvents(OutputStream output, boolean recorded) throws IOException {
        output.write("\n--- Recent workspace compatibility events ---\n".getBytes(StandardCharsets.UTF_8));
        File snapshot = null;
        try {
            snapshot = File.createTempFile("workspace-compat-", ".log", context.getCacheDir());
            boolean hasReadLogs = canReadSystemLogs();
            boolean useRoot = recorded && !hasReadLogs;
            List<String> arguments = new ArrayList<>(LOGCAT_PREFIX_ARGUMENTS);
            arguments.addAll(List.of("-d", "-s", WorkspaceDiagnostics.TAG + ":I"));
            if (!hasReadLogs && !useRoot) arguments.add(0, "--pid=" + android.os.Process.myPid());
            String status = dumpLog(snapshot, arguments, useRoot, true);
            output.write(("compat_snapshot_access=" + (useRoot ? "su" : hasReadLogs ? "read_logs" : "app_only")
                    + " result=" + status + "\n").getBytes(StandardCharsets.UTF_8));
            if (!"ok".equals(status) && (hasReadLogs || useRoot)) {
                arguments.add(0, "--pid=" + android.os.Process.myPid());
                status = dumpLog(snapshot, arguments, false, true);
                useRoot = false;
                hasReadLogs = false;
                output.write(("compat_snapshot_access=app_only result=" + status + "\n")
                        .getBytes(StandardCharsets.UTF_8));
            }
            if ("ok".equals(status)) {
                output.write((describeOrigins(snapshot, useRoot || hasReadLogs) + "\n").getBytes(StandardCharsets.UTF_8));
                copyCompatibilityTail(snapshot, output);
            }
        } catch (IOException | SecurityException unavailable) {
            Log.w(TAG, "Cannot read recent workspace compatibility events", unavailable);
            output.write("compat_snapshot=unavailable\n".getBytes(StandardCharsets.UTF_8));
        } finally {
            if (snapshot != null && !snapshot.delete()) Log.w(TAG, "Cannot remove compatibility log snapshot");
        }
    }

    private String dumpLog(File snapshot, List<String> arguments, boolean useRoot, boolean requireCompatEvents) {
        Process reader = null;
        try {
            reader = logcat(arguments, useRoot).redirectOutput(snapshot).start();
            if (!reader.waitFor(COMPAT_SNAPSHOT_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                return "timed_out";
            }
            if (reader.exitValue() != 0) {
                return "logcat_exit_" + reader.exitValue();
            }
            if (!requireCompatEvents) return "ok";
            try (BufferedReader lines = new BufferedReader(new InputStreamReader(
                    new FileInputStream(snapshot), StandardCharsets.UTF_8))) {
                String line;
                while ((line = lines.readLine()) != null) {
                    if (line.contains(" " + WorkspaceDiagnostics.TAG + ": event=")) {
                        return "ok";
                    }
                }
            }
            return "no_events_visible";
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return "interrupted";
        } catch (IOException | SecurityException unavailable) {
            Log.w(TAG, "Cannot run compatibility log snapshot; useRoot=" + useRoot, unavailable);
            return "unavailable";
        } finally {
            if (reader != null && reader.isAlive()) {
                reader.destroyForcibly();
            }
        }
    }

    private void copyCompatibilityTail(File snapshot, OutputStream output) throws IOException {
        try (FileInputStream input = new FileInputStream(snapshot)) {
            long skip = snapshot.length() - COMPAT_EXPORT_LIMIT_BYTES;
            if (skip > 0 && input.skip(skip) > 0) {
                output.write("compat_snapshot=truncated_to_recent_events\n".getBytes(StandardCharsets.UTF_8));
                int value;
                do {
                    value = input.read();
                } while (value != -1 && value != '\n');
            }
            byte[] buffer = new byte[16 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
        }
    }

    private String describeOrigins(File snapshot, boolean requestedSystemAccess) throws IOException {
        boolean system = false;
        boolean launcher = false;
        boolean app = false;
        String launcherPackage = describeHome().split(" ", 2)[0];
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(
                new FileInputStream(snapshot), StandardCharsets.UTF_8))) {
            for (String line; (line = lines.readLine()) != null;) {
                if (!line.contains(" " + WorkspaceDiagnostics.TAG + ": event=")) continue;
                system |= line.contains(" origin=system_server ") || line.contains(" process=system_server ");
                launcher |= line.contains(" origin=" + launcherPackage + " ")
                        || line.contains(" event=launcher_hooks ") || line.contains(": event=launcher_hooks ");
                app |= line.contains(" origin=" + context.getPackageName() + " ");
            }
        }
        return "compat_origins system_server=" + (system ? "seen" : "not_seen")
                + " launcher=" + (launcher ? "seen" : "not_seen") + " app=" + (app ? "seen" : "not_seen")
                + " system_access_requested=" + requestedSystemAccess
                + " (not_seen can mean access restriction or an empty/rotated log buffer)";
    }

    private String buildSessionHeader() {
        return "VanStep compatibility report v" + WorkspaceDiagnostics.SCHEMA + "\n"
                + "key=origin/pid/seq; t=ms_since_boot; slots=slot/request/task@bounds_px\n"
                + "scope=compatibility_events_only; missing process logs do not prove hook absence\n"
                + "session_started_at=" + formatReadableTimestamp(sessionStartedAtMillis) + "\n"
                + "report_time=" + formatReadableTimestamp(System.currentTimeMillis()) + "\n"
                + "app_version=" + readAppVersion() + "\n"
                + "device=" + Build.MANUFACTURER + " " + Build.MODEL + " (" + Build.DEVICE + ")\n"
                + "android=" + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")\n"
                + "rom_build=" + Build.DISPLAY + " (" + Build.VERSION.INCREMENTAL + ")\n"
                + "build_fingerprint=" + Build.FINGERPRINT + "\n"
                + "security_patch=" + Build.VERSION.SECURITY_PATCH + "\n"
                + "hardware=" + Build.HARDWARE + " abis=" + String.join(",", Build.SUPPORTED_ABIS) + "\n"
                + "default_home=" + describeHome() + "\n"
                + "default_display=" + describeDisplay() + "\n"
                + "----------------------------------------\n";
    }

    private String describeHome() {
        PackageManager packages = context.getPackageManager();
        try {
            ResolveInfo home = packages.resolveActivity(new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
            if (home == null || home.activityInfo == null) return "unresolved";
            String name = home.activityInfo.packageName;
            PackageInfo info = packages.getPackageInfo(name, 0);
            return name + " " + info.versionName + " (" + info.getLongVersionCode() + ")";
        } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {
            return "unavailable";
        }
    }

    private String describeDisplay() {
        DisplayManager displays = context.getSystemService(DisplayManager.class);
        Display display = displays == null ? null : displays.getDisplay(Display.DEFAULT_DISPLAY);
        if (display == null) return "unavailable";
        DisplayMetrics metrics = new DisplayMetrics();
        display.getRealMetrics(metrics);
        return metrics.widthPixels + "x" + metrics.heightPixels + " densityDpi=" + metrics.densityDpi
                + " rotation=" + display.getRotation() + " refreshHz=" + display.getRefreshRate();
    }

    private String readAppVersion() {
        try {
            PackageInfo packageInfo = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            long versionCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? packageInfo.getLongVersionCode()
                    : packageInfo.versionCode;
            return packageInfo.versionName + " (" + versionCode + ")";
        } catch (PackageManager.NameNotFoundException error) {
            return "unknown";
        }
    }

    private void appendMarkerLocked(String text) {
        if (sessionFile == null) {
            return;
        }
        try (FileOutputStream outputStream = new FileOutputStream(sessionFile, true)) {
            outputStream.write(text.getBytes(StandardCharsets.UTF_8));
            outputStream.flush();
        } catch (IOException error) {
            Log.e(TAG, "Unable to append session log marker", error);
        }
    }

    public static String createExportFileName(long timestampMillis) {
        return "VanStep-log-"
                + new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US)
                .format(new Date(timestampMillis))
                + ".txt";
    }

    private static String formatReadableTimestamp(long timestampMillis) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US)
                .format(new Date(timestampMillis));
    }

    public interface ExportCallback {
        void onComplete(ExportResult result);
    }

    public static final class ExportResult {
        private final boolean successful;
        private final String fileName;
        private final String errorMessage;

        private ExportResult(boolean successful, String fileName, String errorMessage) {
            this.successful = successful;
            this.fileName = fileName;
            this.errorMessage = errorMessage;
        }

        public static ExportResult success(String fileName) {
            return new ExportResult(true, fileName, null);
        }

        public static ExportResult failure(String errorMessage) {
            String message = errorMessage == null || errorMessage.trim().isEmpty()
                    ? "unknown error"
                    : errorMessage;
            return new ExportResult(false, null, message);
        }

        public boolean isSuccessful() {
            return successful;
        }

        public String getFileName() {
            return fileName;
        }

        public String getErrorMessage() {
            return errorMessage;
        }
    }
}
