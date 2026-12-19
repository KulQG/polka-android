package ru.polkann.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

final class AppUpdater {
    private static final String APK_NAME = "Polka-Android.apk";
    private static final String REPOSITORY = "/KulQG/polka-android/releases/";
    private static final String GITHUB = "https://github.com" + REPOSITORY;
    private static final String MANIFEST_URL = GITHUB + "latest/download/update.json";
    private static final String TAG = "v[0-9]+(?:\\.[0-9]+){1,2}";
    private static final Pattern RELEASE_PATH = Pattern.compile("^" + REPOSITORY +
            "(?:latest/download|download/" + TAG + ")/(?:update\\.json|Polka-Android\\.apk)$");
    private static final int REQUEST_SOURCE_PERMISSION = 284;
    private static final int BUFFER_SIZE = 64 * 1024;
    private static final int MAX_MANIFEST_BYTES = 16 * 1024;
    private static final long MAX_APK_BYTES = 256L * 1024 * 1024;
    private static final long AUTOMATIC_INTERVAL_MS = 60 * 60 * 1000;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final WeakHashMap<Activity, AlertDialog> DIALOGS = new WeakHashMap<>();

    // These fields are accessed only on the main thread.
    private static long lastAutomaticCheck = -AUTOMATIC_INTERVAL_MS;
    private static boolean checking;
    private static boolean manualCheck;
    private static boolean downloading;

    private AppUpdater() {}

    static void check(Activity activity, boolean manual) {
        if (downloading) {
            if (manual) toast(activity, "Обновление уже скачивается");
            return;
        }
        if (checking) {
            manualCheck |= manual;
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (!manual && now - lastAutomaticCheck < AUTOMATIC_INTERVAL_MS) return;
        lastAutomaticCheck = now;
        checking = true;
        manualCheck = manual;
        if (manual) toast(activity, "Проверяем обновления…");

        WORK.execute(() -> {
            try {
                Release release = fetchRelease();
                boolean newer = release.versionCode > versionCode(installedPackage(activity));
                activity.runOnUiThread(() -> {
                    checking = false;
                    if (newer && active(activity)) {
                        offerDownload(activity, release);
                    } else if (manualCheck) {
                        toast(activity, "У вас последняя версия");
                    }
                });
            } catch (IOException | JSONException | PackageManager.NameNotFoundException ex) {
                activity.runOnUiThread(() -> {
                    checking = false;
                    if (manualCheck) toast(activity, "Не удалось проверить обновления. Попробуйте позже.");
                });
            }
        });
    }

    static void onDestroy(Activity activity) {
        AlertDialog dialog = DIALOGS.remove(activity);
        if (dialog != null) dialog.cancel();
    }

    static void onActivityResult(Activity activity, int requestCode) {
        if (requestCode != REQUEST_SOURCE_PERMISSION) return;
        if (activity.getPackageManager().canRequestPackageInstalls()) {
            launchInstaller(activity, cachedApk(activity));
        } else {
            toast(activity, "Для обновления разрешите установку из «Полки»");
        }
    }

    private static void offerDownload(Activity activity, Release release) {
        show(activity, new AlertDialog.Builder(activity)
                .setTitle("Доступна «Полка» " + release.versionName)
                .setMessage("Скачайте новую версию. Android попросит подтвердить установку.")
                .setNegativeButton("Позже", null)
                .setPositiveButton("Скачать", (dialog, button) -> download(activity, release))
                .create());
    }

    private static void download(Activity activity, Release release) {
        if (downloading) return;
        downloading = true;
        AtomicBoolean cancelled = new AtomicBoolean();
        ProgressBar progress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setMax(100);
        FrameLayout content = new FrameLayout(activity);
        int inset = Math.round(24 * activity.getResources().getDisplayMetrics().density);
        content.setPadding(inset, inset, inset, inset);
        content.addView(progress, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Скачиваем обновление")
                .setView(content)
                .setNegativeButton("Отмена", (ignored, button) -> cancelled.set(true))
                .create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnCancelListener(ignored -> cancelled.set(true));
        show(activity, dialog);

        WORK.execute(() -> {
            try {
                File apk = downloadAndVerify(activity, release, cancelled, percent ->
                        activity.runOnUiThread(() -> {
                            if (!dialog.isShowing()) return;
                            progress.setIndeterminate(false);
                            progress.setProgress(percent);
                        }));
                activity.runOnUiThread(() -> {
                    downloading = false;
                    if (dialog.isShowing()) dialog.dismiss();
                    if (!cancelled.get() && active(activity)) requestInstall(activity, apk);
                });
            } catch (IOException | PackageManager.NameNotFoundException ex) {
                activity.runOnUiThread(() -> {
                    downloading = false;
                    if (dialog.isShowing()) dialog.dismiss();
                    if (cancelled.get()) return;
                    toast(activity, ex instanceof VerificationException
                            ? "Обновление не прошло проверку. Установка отменена."
                            : "Не удалось скачать обновление. Попробуйте позже.");
                });
            }
        });
    }

    static void requestInstall(Activity activity, File apk) {
        if (activity.getPackageManager().canRequestPackageInstalls()) {
            launchInstaller(activity, apk);
            return;
        }
        show(activity, new AlertDialog.Builder(activity)
                .setTitle("Разрешение на обновление")
                .setMessage("Разрешите «Полке» запускать установку. После возврата Android покажет окно подтверждения.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Открыть настройки", (dialog, button) -> {
                    try {
                        Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + activity.getPackageName()));
                        activity.startActivityForResult(settings, REQUEST_SOURCE_PERMISSION);
                    } catch (RuntimeException ex) {
                        toast(activity, "Android не смог открыть настройки установки");
                    }
                })
                .create());
    }

    @SuppressWarnings("deprecation") // Invokes the system installer on Android 8 and newer.
    private static void launchInstaller(Activity activity, File apk) {
        if (!apk.isFile()) {
            toast(activity, "Файл обновления недоступен. Скачайте его снова.");
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".updates", apk);
            Intent install = new Intent(Intent.ACTION_INSTALL_PACKAGE, uri);
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(install);
        } catch (RuntimeException ex) {
            toast(activity, "Android не смог открыть установщик");
        }
    }

    private static File downloadAndVerify(Context context, Release release, AtomicBoolean cancelled,
                                          Progress onProgress)
            throws IOException, PackageManager.NameNotFoundException {
        File cached = cachedApk(context);
        if (cached.isFile()) {
            try {
                verifyArchive(context, cached, release);
                return cached;
            } catch (VerificationException ignored) {
                // The cache can contain a previous release.
            }
        }

        File temporary = File.createTempFile("update-", ".apk", context.getCacheDir());
        try {
            HttpsURLConnection connection = connect(release.apkUrl);
            try {
                long length = connection.getContentLengthLong();
                if (length > MAX_APK_BYTES) throw new IOException("APK is too large");
                try (InputStream input = connection.getInputStream();
                     FileOutputStream output = new FileOutputStream(temporary)) {
                    byte[] buffer = new byte[BUFFER_SIZE];
                    long total = 0;
                    int previousPercent = -1;
                    while (!cancelled.get()) {
                        int count = input.read(buffer);
                        if (count < 0) break;
                        total += count;
                        if (total > MAX_APK_BYTES) throw new IOException("APK is too large");
                        output.write(buffer, 0, count);
                        if (length > 0) {
                            int percent = (int) Math.min(100, total * 100 / length);
                            if (percent != previousPercent) onProgress.update(percent);
                            previousPercent = percent;
                        }
                    }
                }
            } finally {
                connection.disconnect();
            }
            if (cancelled.get()) throw new IOException("Download cancelled");
            verifyArchive(context, temporary, release);
            File directory = cached.getParentFile();
            if (!directory.isDirectory() && !directory.mkdirs()) {
                throw new IOException("Could not create update directory");
            }
            Files.move(temporary.toPath(), cached.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return cached;
        } finally {
            Files.deleteIfExists(temporary.toPath());
        }
    }

    static void verifyArchive(Context context, File apk, Release release)
            throws IOException, PackageManager.NameNotFoundException {
        if (apk.length() > MAX_APK_BYTES || !sha256(apk).equals(release.sha256)) {
            throw new VerificationException("Unexpected file digest");
        }
        PackageManager manager = context.getPackageManager();
        PackageInfo archive = manager.getPackageArchiveInfo(apk.getAbsolutePath(), signatureFlag());
        PackageInfo installed = installedPackage(context);
        if (archive == null || !context.getPackageName().equals(archive.packageName)
                || versionCode(archive) != release.versionCode
                || versionCode(archive) <= versionCode(installed)
                || !release.versionName.equals(archive.versionName)) {
            throw new VerificationException("Unexpected archive identity");
        }
        Signature[] expected = signers(installed);
        Signature[] received = signers(archive);
        if (expected == null || expected.length == 0 || received == null
                || !new HashSet<>(Arrays.asList(expected)).equals(new HashSet<>(Arrays.asList(received)))) {
            throw new VerificationException("Unexpected signing certificate");
        }
    }

    static String sha256(File apk) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new AssertionError(ex);
        }
        try (DigestInputStream stream = new DigestInputStream(Files.newInputStream(apk.toPath()), digest)) {
            byte[] buffer = new byte[BUFFER_SIZE];
            while (stream.read(buffer) != -1) {
                // DigestInputStream handles the data.
            }
        }
        StringBuilder hex = new StringBuilder(64);
        for (byte value : digest.digest()) {
            hex.append(Character.forDigit((value & 0xFF) >>> 4, 16));
            hex.append(Character.forDigit(value & 0x0F, 16));
        }
        return hex.toString();
    }

    private static Release fetchRelease() throws IOException, JSONException {
        HttpsURLConnection connection = connect(MANIFEST_URL);
        try (InputStream input = connection.getInputStream()) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > MAX_MANIFEST_BYTES) throw new IOException("Manifest is too large");
                output.write(buffer, 0, count);
            }
            return parseRelease(output.toString(StandardCharsets.UTF_8.name()));
        } finally {
            connection.disconnect();
        }
    }

    static Release parseRelease(String json) throws JSONException {
        JSONObject data = new JSONObject(json);
        Object rawCode = data.get("versionCode");
        Object rawName = data.get("versionName");
        Object rawSha = data.get("sha256");
        Object rawUrl = data.get("apkUrl");
        if (!(rawCode instanceof Integer || rawCode instanceof Long)
                || ((Number) rawCode).longValue() < 1
                || ((Number) rawCode).longValue() > Integer.MAX_VALUE
                || !(rawName instanceof String) || !(rawSha instanceof String)
                || !(rawUrl instanceof String)) {
            throw new JSONException("Invalid update manifest");
        }
        String name = (String) rawName;
        String sha256 = ((String) rawSha).toLowerCase(Locale.ROOT);
        String apkUrl = (String) rawUrl;
        if (!("v" + name).matches(TAG) || !sha256.matches("[0-9a-f]{64}")
                || !(GITHUB + "download/v" + name + "/" + APK_NAME).equals(apkUrl)) {
            throw new JSONException("Invalid update manifest");
        }
        return new Release(((Number) rawCode).longValue(), name, sha256, apkUrl);
    }

    private static HttpsURLConnection connect(String address) throws IOException {
        URL url = new URL(address);
        for (int attempt = 0; attempt < 6; attempt++) {
            if (!allowedUrl(url)) throw new IOException("Unexpected release URL");
            HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(15_000);
            connection.setReadTimeout(20_000);
            connection.setUseCaches(false);
            connection.setRequestProperty("User-Agent", "Polka-Android");
            boolean connected = false;
            try {
                int status = connection.getResponseCode();
                if (status == HttpsURLConnection.HTTP_OK) {
                    connected = true;
                    return connection;
                }
                String redirect = connection.getHeaderField("Location");
                if (status < 300 || status >= 400 || redirect == null) {
                    throw new IOException("Update HTTP " + status);
                }
                url = new URL(url, redirect);
            } finally {
                if (!connected) connection.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    private static boolean allowedUrl(URL url) {
        if (!"https".equals(url.getProtocol()) || url.getPort() != -1
                || url.getUserInfo() != null || url.getRef() != null) return false;
        String host = url.getHost();
        if ("github.com".equals(host)) {
            return url.getQuery() == null && RELEASE_PATH.matcher(url.getPath()).matches();
        }
        return "release-assets.githubusercontent.com".equals(host)
                || "objects.githubusercontent.com".equals(host);
    }

    static File cachedApk(Context context) {
        return new File(new File(context.getCacheDir(), "updates"), APK_NAME);
    }

    private static PackageInfo installedPackage(Context context) throws PackageManager.NameNotFoundException {
        return context.getPackageManager().getPackageInfo(context.getPackageName(), signatureFlag());
    }

    @SuppressWarnings("deprecation")
    private static int signatureFlag() {
        return Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
    }

    @SuppressWarnings("deprecation")
    private static Signature[] signers(PackageInfo info) {
        if (Build.VERSION.SDK_INT < 28) return info.signatures;
        return info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners();
    }

    @SuppressWarnings("deprecation")
    private static long versionCode(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    private static void show(Activity activity, AlertDialog dialog) {
        AlertDialog previous = DIALOGS.put(activity, dialog);
        if (previous != null) previous.dismiss();
        dialog.setOnDismissListener(ignored -> {
            if (DIALOGS.get(activity) == dialog) DIALOGS.remove(activity);
        });
        dialog.show();
    }

    private static boolean active(Activity activity) {
        return !activity.isFinishing() && !activity.isDestroyed();
    }

    private static void toast(Activity activity, String message) {
        if (active(activity)) Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }

    private interface Progress {
        void update(int percent);
    }

    static final class Release {
        final long versionCode;
        final String versionName;
        final String sha256;
        final String apkUrl;

        Release(long versionCode, String versionName, String sha256, String apkUrl) {
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.sha256 = sha256;
            this.apkUrl = apkUrl;
        }
    }

    private static final class VerificationException extends IOException {
        VerificationException(String message) {
            super(message);
        }
    }
}
