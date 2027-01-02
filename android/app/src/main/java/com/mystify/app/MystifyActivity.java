package com.mystify.app;

import android.app.Activity;
import android.app.NativeActivity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.util.Log;
import android.view.DisplayCutout;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.InputMethodManager;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public class MystifyActivity extends NativeActivity {
    static {
        try {
            System.loadLibrary("mystify");
        } catch (Throwable ignored) {
        }
    }

    private static final String TAG = "Mystify";
    private static final int REQ_PICK_AUDIO = 201;
    private static final int REQ_PICK_FOLDER = 202;
    private static final int REQ_PICK_IMAGE = 203;
    private static final int REQ_PICK_DOWNLOAD_FOLDER = 204;
    private static final int MAX_FOLDER_FILES = 500;
    private static final String[] AUDIO_EXTS = {
            ".mp3", ".m4a", ".aac", ".flac", ".ogg", ".oga", ".wav", ".opus"
    };

    private static native boolean nativeCanGoBack();
    private static native void nativeRequestBack();

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();

    private volatile int insetTop = 0;
    private volatile int insetBottom = 0;
    private volatile int insetLeft = 0;
    private volatile int insetRight = 0;

    private final Object pickLock = new Object();
    private volatile CountDownLatch audioLatch = null;
    private volatile String[] audioResult = new String[0];
    private volatile CountDownLatch folderLatch = null;
    private volatile String folderResult = null;
    private volatile CountDownLatch downloadFolderLatch = null;
    private volatile String downloadFolderResult = null;
    private volatile CountDownLatch imageLatch = null;
    private volatile String imageResult = null;

    private volatile boolean canGoBack = false;
    private boolean backRegistered = false;
    private OnBackInvokedCallback backCallback = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(R.style.Theme_Mystify);
        super.onCreate(savedInstanceState);
        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.parseColor("#080714")));
            window.setStatusBarColor(Color.TRANSPARENT);
            window.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.setNavigationBarContrastEnforced(false);
                window.setStatusBarContrastEnforced(false);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowInsetsController ctrl = window.getInsetsController();
                if (ctrl != null) {
                    ctrl.setSystemBarsAppearance(
                            0,
                            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                    );
                }
            }
            View decor = window.getDecorView();
            if (decor != null) {
                decor.setBackgroundColor(Color.parseColor("#080714"));
                decor.setOnApplyWindowInsetsListener((v, insets) -> {
                    updateInsets(insets);
                    return v.onApplyWindowInsets(insets);
                });
                decor.post(() -> {
                    WindowInsets root = decor.getRootWindowInsets();
                    if (root != null) {
                        updateInsets(root);
                    }
                });
            }
        }
        // Prepare Android 13+ predictive back callback (registered at PRIORITY_OVERLAY whenever canGoBack is true).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            backCallback = this::handleBackGesture;
            updateBackCallbackRegistration(canGoBack);
        }
        // Reasonable fallback before the first WindowInsets dispatch arrives.
        fallbackInsets();
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 101);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            updateBackCallbackRegistration(canGoBack);
        }
    }

    @Override
    protected void onDestroy() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backCallback != null) {
            updateBackCallbackRegistration(false);
            backCallback = null;
        }
        releaseAllLatches();
        ioExecutor.shutdownNow();
        super.onDestroy();
    }

    /** Called from Rust via JNI whenever back-navigation availability changes. */
    public void setCanGoBack(final boolean can) {
        canGoBack = can;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            mainHandler.post(() -> updateBackCallbackRegistration(can));
        }
    }

    private void updateBackCallbackRegistration(boolean shouldIntercept) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || backCallback == null) {
            return;
        }
        try {
            if (shouldIntercept && !backRegistered) {
                getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                        OnBackInvokedDispatcher.PRIORITY_OVERLAY,
                        backCallback
                );
                backRegistered = true;
            } else if (!shouldIntercept && backRegistered) {
                getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backCallback);
                backRegistered = false;
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to update back callback registration", e);
        }
    }

    private void releaseAllLatches() {
        CountDownLatch a = audioLatch;
        if (a != null) {
            audioLatch = null;
            a.countDown();
        }
        CountDownLatch f = folderLatch;
        if (f != null) {
            folderLatch = null;
            f.countDown();
        }
        CountDownLatch df = downloadFolderLatch;
        if (df != null) {
            downloadFolderLatch = null;
            df.countDown();
        }
        CountDownLatch i = imageLatch;
        if (i != null) {
            imageLatch = null;
            i.countDown();
        }
    }

    private void handleBackGesture() {
        boolean canBack = canGoBack;
        if (!canBack) {
            try {
                canBack = nativeCanGoBack();
            } catch (UnsatisfiedLinkError e) {
                Log.w(TAG, "nativeCanGoBack unavailable", e);
            }
        }
        if (canBack) {
            try {
                nativeRequestBack();
            } catch (UnsatisfiedLinkError e) {
                Log.w(TAG, "nativeRequestBack unavailable", e);
            }
        } else {
            moveTaskToBack(true);
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        handleBackGesture();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event != null && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                handleBackGesture();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private void fallbackInsets() {
        if (insetTop == 0) {
            int resId = getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (resId > 0) {
                insetTop = getResources().getDimensionPixelSize(resId);
            }
        }
        if (insetBottom == 0) {
            int resId = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
            if (resId > 0) {
                insetBottom = getResources().getDimensionPixelSize(resId);
            }
        }
    }

    private void updateInsets(WindowInsets insets) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Insets safe = insets.getInsets(
                    WindowInsets.Type.statusBars()
                            | WindowInsets.Type.navigationBars()
                            | WindowInsets.Type.displayCutout()
                            | WindowInsets.Type.ime()
            );
            insetTop = safe.top;
            insetBottom = safe.bottom;
            insetLeft = safe.left;
            insetRight = safe.right;
        } else {
            int top = insets.getSystemWindowInsetTop();
            int bottom = insets.getSystemWindowInsetBottom();
            int left = insets.getSystemWindowInsetLeft();
            int right = insets.getSystemWindowInsetRight();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                DisplayCutout cutout = insets.getDisplayCutout();
                if (cutout != null) {
                    top = Math.max(top, cutout.getSafeInsetTop());
                    bottom = Math.max(bottom, cutout.getSafeInsetBottom());
                    left = Math.max(left, cutout.getSafeInsetLeft());
                    right = Math.max(right, cutout.getSafeInsetRight());
                }
            }
            insetTop = top;
            insetBottom = bottom;
            insetLeft = left;
            insetRight = right;
        }
    }

    /** Called from Rust via JNI: returns [top, bottom, left, right] safe insets in physical pixels. */
    public int[] getSafeInsets() {
        return new int[]{insetTop, insetBottom, insetLeft, insetRight};
    }

    /** Called from Rust via JNI to show or hide the Android soft keyboard. */
    public void setKeyboardVisible(final boolean visible) {
        mainHandler.post(() -> {
            try {
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                View decor = getWindow() != null ? getWindow().getDecorView() : null;
                if (imm == null || decor == null) {
                    return;
                }
                if (visible) {
                    decor.requestFocus();
                    imm.showSoftInput(decor, InputMethodManager.SHOW_IMPLICIT);
                } else {
                    imm.hideSoftInputFromWindow(decor.getWindowToken(), 0);
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to toggle keyboard", e);
            }
        });
    }

    /** Called from Rust via JNI to open Spotify OAuth and external links in the browser. */
    public void openUrl(final String url) {
        mainHandler.post(() -> {
            try {
                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } catch (Exception e) {
                Log.w(TAG, "Failed to open URL: " + url, e);
            }
        });
    }

    /** Called from Rust via JNI to open Android's native Share sheet. */
    public void shareText(final String text, final String subject) {
        if (text == null || text.isEmpty()) {
            return;
        }
        mainHandler.post(() -> {
            try {
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("text/plain");
                send.putExtra(Intent.EXTRA_TEXT, text);
                if (subject != null && !subject.isEmpty()) {
                    send.putExtra(Intent.EXTRA_SUBJECT, subject);
                }
                Intent chooser = Intent.createChooser(send, "Share");
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(chooser);
            } catch (Exception e) {
                Log.w(TAG, "Failed to open share sheet for: " + text, e);
            }
        });
    }

    /** Called from Rust via JNI to write text to the Android clipboard. */
    public void setClipboardText(final String text) {
        mainHandler.post(() -> {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("Mystify", text));
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to set clipboard text", e);
            }
        });
    }

    /** Called from Rust via JNI to read text from the Android clipboard. */
    public String getClipboardText() {
        final AtomicReference<String> result = new AtomicReference<>(null);
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return readClipboardOnMainThread();
        }
        final CountDownLatch latch = new CountDownLatch(1);
        mainHandler.post(() -> {
            result.set(readClipboardOnMainThread());
            latch.countDown();
        });
        try {
            latch.await(500, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        return result.get();
    }

    private String readClipboardOnMainThread() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()) {
                ClipData clip = cm.getPrimaryClip();
                if (clip != null && clip.getItemCount() > 0) {
                    CharSequence cs = clip.getItemAt(0).coerceToText(this);
                    if (cs != null) {
                        return cs.toString();
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to read clipboard text", e);
        }
        return null;
    }

    /** Called from Rust via JNI to identify the device in Spotify Connect. */
    public String getDeviceModel() {
        String manufacturer = Build.MANUFACTURER != null ? Build.MANUFACTURER.trim() : "";
        String model = Build.MODEL != null ? Build.MODEL.trim() : "Android";
        if (!manufacturer.isEmpty() && !model.toLowerCase(Locale.ROOT).startsWith(manufacturer.toLowerCase(Locale.ROOT))) {
            return manufacturer + " " + model;
        }
        return model;
    }

    /** Called from Rust via JNI on a background thread to pick one or more audio files via SAF. */
    public String[] pickAudioFiles() {
        CountDownLatch latch;
        synchronized (pickLock) {
            if (audioLatch != null) {
                return new String[0];
            }
            audioResult = new String[0];
            latch = new CountDownLatch(1);
            audioLatch = latch;
        }
        mainHandler.post(() -> {
            try {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("audio/*");
                intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                        "audio/*", "application/ogg", "audio/flac", "audio/mp4", "audio/mpeg", "audio/wav", "audio/x-wav"
                });
                startActivityForResult(intent, REQ_PICK_AUDIO);
            } catch (Exception e) {
                Log.w(TAG, "Failed to launch audio picker", e);
                CountDownLatch l = audioLatch;
                audioLatch = null;
                if (l != null) l.countDown();
            }
        });
        try {
            latch.await(180, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        return audioResult != null ? audioResult : new String[0];
    }

    /** Called from Rust via JNI on a background thread to pick a music folder via SAF. */
    public String pickFolder() {
        CountDownLatch latch;
        synchronized (pickLock) {
            if (folderLatch != null) {
                return null;
            }
            folderResult = null;
            latch = new CountDownLatch(1);
            folderLatch = latch;
        }
        mainHandler.post(() -> {
            try {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                startActivityForResult(intent, REQ_PICK_FOLDER);
            } catch (Exception e) {
                Log.w(TAG, "Failed to launch folder picker", e);
                CountDownLatch l = folderLatch;
                folderLatch = null;
                if (l != null) l.countDown();
            }
        });
        try {
            latch.await(180, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        return folderResult;
    }

    /** Called from Rust via JNI on a background thread to pick a writable download folder via SAF. */
    public String pickDownloadFolder() {
        CountDownLatch latch;
        synchronized (pickLock) {
            if (downloadFolderLatch != null) {
                return null;
            }
            downloadFolderResult = null;
            latch = new CountDownLatch(1);
            downloadFolderLatch = latch;
        }
        mainHandler.post(() -> {
            try {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                intent.addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                );
                startActivityForResult(intent, REQ_PICK_DOWNLOAD_FOLDER);
            } catch (Exception e) {
                Log.w(TAG, "Failed to launch download folder picker", e);
                CountDownLatch l = downloadFolderLatch;
                downloadFolderLatch = null;
                if (l != null) l.countDown();
            }
        });
        try {
            latch.await(180, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        return downloadFolderResult;
    }

    /** Called from Rust via JNI to get a writable default download directory on Android. */
    public String getDefaultDownloadDir() {
        File dir = getExternalFilesDir(Environment.DIRECTORY_MUSIC);
        if (dir == null) {
            dir = new File(getFilesDir(), "Downloads");
        }
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir.getAbsolutePath();
    }

    /** Called from Rust via JNI to write an exported audio file directly into a SAF tree folder. */
    public boolean saveFileToTree(
            final String treeUriStr,
            final String fileName,
            final String mimeType,
            final String srcPath
    ) {
        if (treeUriStr == null || fileName == null || srcPath == null) {
            return false;
        }
        try {
            Uri treeUri = Uri.parse(treeUriStr);
            String parentDocId = DocumentsContract.getTreeDocumentId(treeUri);
            ContentResolver cr = getContentResolver();
            Uri parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId);

            // Replace an existing file with the same display name if present.
            Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId);
            String[] proj = new String[]{
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
            };
            try (Cursor c = cr.query(childrenUri, proj, null, null, null)) {
                if (c != null) {
                    while (c.moveToNext()) {
                        String existingName = c.getString(1);
                        if (fileName.equals(existingName)) {
                            String existingId = c.getString(0);
                            Uri existingUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, existingId);
                            try {
                                DocumentsContract.deleteDocument(cr, existingUri);
                            } catch (Exception ignored) {
                            }
                            break;
                        }
                    }
                }
            } catch (Exception ignored) {
            }

            String mime = (mimeType != null && !mimeType.isEmpty()) ? mimeType : "application/octet-stream";
            Uri created = DocumentsContract.createDocument(cr, parentDocUri, mime, fileName);
            if (created == null) {
                Log.w(TAG, "createDocument returned null for " + fileName + " in " + treeUriStr);
                return false;
            }
            File src = new File(srcPath);
            try (InputStream in = new FileInputStream(src);
                 OutputStream out = cr.openOutputStream(created, "w")) {
                if (out == null) {
                    try {
                        DocumentsContract.deleteDocument(cr, created);
                    } catch (Exception ignored) {
                    }
                    return false;
                }
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) >= 0) {
                    out.write(buf, 0, n);
                }
                out.flush();
                return true;
            }
        } catch (Exception e) {
            Log.w(TAG, "saveFileToTree failed for " + fileName + " in " + treeUriStr, e);
            return false;
        }
    }

    /** Called from Rust via JNI on a background thread to pick an image via SAF. */
    public String pickImage() {
        CountDownLatch latch;
        synchronized (pickLock) {
            if (imageLatch != null) {
                return null;
            }
            imageResult = null;
            latch = new CountDownLatch(1);
            imageLatch = latch;
        }
        mainHandler.post(() -> {
            try {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("image/*");
                startActivityForResult(intent, REQ_PICK_IMAGE);
            } catch (Exception e) {
                Log.w(TAG, "Failed to launch image picker", e);
                CountDownLatch l = imageLatch;
                imageLatch = null;
                if (l != null) l.countDown();
            }
        });
        try {
            latch.await(180, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        return imageResult;
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_AUDIO) {
            final CountDownLatch latch = audioLatch;
            if (resultCode != Activity.RESULT_OK || data == null) {
                audioResult = new String[0];
                audioLatch = null;
                if (latch != null) latch.countDown();
                return;
            }
            final List<Uri> uris = new ArrayList<>();
            if (data.getClipData() != null) {
                ClipData clip = data.getClipData();
                for (int i = 0; i < clip.getItemCount(); i++) {
                    Uri u = clip.getItemAt(i).getUri();
                    if (u != null) uris.add(u);
                }
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
            ioExecutor.execute(() -> {
                try {
                    List<String> paths = new ArrayList<>();
                    File dir = new File(getCacheDir(), "picked_audio");
                    if (!dir.exists()) dir.mkdirs();
                    for (Uri uri : uris) {
                        File copied = copyUriToDir(uri, dir, true);
                        if (copied != null) {
                            paths.add(copied.getAbsolutePath());
                        }
                    }
                    audioResult = paths.toArray(new String[0]);
                } catch (Exception e) {
                    Log.w(TAG, "Error copying picked audio", e);
                    audioResult = new String[0];
                } finally {
                    audioLatch = null;
                    if (latch != null) latch.countDown();
                }
            });
        } else if (requestCode == REQ_PICK_FOLDER) {
            final CountDownLatch latch = folderLatch;
            if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
                folderResult = null;
                folderLatch = null;
                if (latch != null) latch.countDown();
                return;
            }
            final Uri treeUri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(
                        treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                );
            } catch (Exception ignored) {
            }
            ioExecutor.execute(() -> {
                try {
                    folderResult = resolveOrCopyFolder(treeUri);
                } catch (Exception e) {
                    Log.w(TAG, "Error importing picked folder", e);
                    folderResult = null;
                } finally {
                    folderLatch = null;
                    if (latch != null) latch.countDown();
                }
            });
        } else if (requestCode == REQ_PICK_DOWNLOAD_FOLDER) {
            final CountDownLatch latch = downloadFolderLatch;
            if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
                downloadFolderResult = null;
                downloadFolderLatch = null;
                if (latch != null) latch.countDown();
                return;
            }
            final Uri treeUri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(
                        treeUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                );
            } catch (Exception e) {
                Log.w(TAG, "takePersistableUriPermission failed for download folder", e);
            }
            downloadFolderResult = treeUri.toString();
            downloadFolderLatch = null;
            if (latch != null) latch.countDown();
        } else if (requestCode == REQ_PICK_IMAGE) {
            final CountDownLatch latch = imageLatch;
            if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
                imageResult = null;
                imageLatch = null;
                if (latch != null) latch.countDown();
                return;
            }
            final Uri uri = data.getData();
            ioExecutor.execute(() -> {
                try {
                    File dir = new File(getCacheDir(), "picked_images");
                    if (!dir.exists()) dir.mkdirs();
                    File copied = copyUriToDir(uri, dir, false);
                    imageResult = copied != null ? copied.getAbsolutePath() : null;
                } catch (Exception e) {
                    Log.w(TAG, "Error copying picked image", e);
                    imageResult = null;
                } finally {
                    imageLatch = null;
                    if (latch != null) latch.countDown();
                }
            });
        }
    }

    private String resolveOrCopyFolder(Uri treeUri) {
        String docId = DocumentsContract.getTreeDocumentId(treeUri);
        if (docId != null && docId.startsWith("primary:")) {
            String rel = docId.substring("primary:".length());
            File direct = rel.isEmpty()
                    ? new File("/storage/emulated/0")
                    : new File("/storage/emulated/0/" + rel);
            if (direct.isDirectory() && direct.canRead()) {
                File[] test = direct.listFiles();
                if (test != null) {
                    return direct.getAbsolutePath();
                }
            }
        }
        String folderName = sanitizeName(docId != null ? docId.replace(':', '_').replace('/', '_') : "Music");
        File destRoot = new File(new File(getFilesDir(), "imported_folders"), folderName);
        if (!destRoot.exists()) destRoot.mkdirs();
        int[] count = new int[]{0};
        copyTreeRecursive(treeUri, docId, destRoot, count);
        return destRoot.getAbsolutePath();
    }

    private void copyTreeRecursive(Uri treeUri, String parentDocId, File destDir, int[] count) {
        if (parentDocId == null || count[0] >= MAX_FOLDER_FILES) {
            return;
        }
        ContentResolver cr = getContentResolver();
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId);
        String[] projection = new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };
        try (Cursor c = cr.query(childrenUri, projection, null, null, null)) {
            if (c == null) return;
            while (c.moveToNext() && count[0] < MAX_FOLDER_FILES) {
                String childId = c.getString(0);
                String name = c.getString(1);
                String mime = c.getString(2);
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    File subDir = new File(destDir, sanitizeName(name != null ? name : "folder"));
                    if (!subDir.exists()) subDir.mkdirs();
                    copyTreeRecursive(treeUri, childId, subDir, count);
                } else if (isAudioName(name) || isSidecarName(name)) {
                    Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId);
                    File target = new File(destDir, sanitizeName(name));
                    if (!target.exists()) {
                        if (copyUriToFile(docUri, target) && isAudioName(name)) {
                            count[0]++;
                        }
                    } else if (isAudioName(name)) {
                        count[0]++;
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to read folder tree: " + parentDocId, e);
        }
    }

    private File copyUriToDir(Uri uri, File dir, boolean ensureAudioExt) {
        String name = queryDisplayName(uri);
        if (name == null || name.isEmpty()) {
            name = "file_" + System.currentTimeMillis();
        }
        name = sanitizeName(name);
        if (ensureAudioExt && !isAudioName(name)) {
            String ext = extensionFromMime(getContentResolver().getType(uri));
            name = name + (ext != null ? ext : ".mp3");
        }
        File target = new File(dir, name);
        if (target.exists()) {
            int dot = name.lastIndexOf('.');
            String base = dot > 0 ? name.substring(0, dot) : name;
            String ext = dot > 0 ? name.substring(dot) : "";
            target = new File(dir, base + "_" + (System.currentTimeMillis() % 100000) + ext);
        }
        return copyUriToFile(uri, target) ? target : null;
    }

    private boolean copyUriToFile(Uri uri, File target) {
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(target)) {
            if (in == null) return false;
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
            out.flush();
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Copy failed for " + uri, e);
            return false;
        }
    }

    private String queryDisplayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                return c.getString(0);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static boolean isAudioName(String name) {
        if (name == null) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        for (String ext : AUDIO_EXTS) {
            if (lower.endsWith(ext)) return true;
        }
        return false;
    }

    private static boolean isSidecarName(String name) {
        if (name == null) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".lrc") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png");
    }

    private static String extensionFromMime(String mime) {
        if (mime == null) return null;
        switch (mime.toLowerCase(Locale.ROOT)) {
            case "audio/mpeg": return ".mp3";
            case "audio/mp4":
            case "audio/m4a":
            case "audio/x-m4a": return ".m4a";
            case "audio/aac": return ".aac";
            case "audio/flac":
            case "audio/x-flac": return ".flac";
            case "audio/ogg":
            case "application/ogg": return ".ogg";
            case "audio/wav":
            case "audio/x-wav": return ".wav";
            case "audio/opus": return ".opus";
            default: return null;
        }
    }

    private static String sanitizeName(String name) {
        if (name == null || name.isEmpty()) return "item";
        return name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
    }

    /**
     * Called from Rust via JNI when `swash` cannot rasterize a color emoji glyph
     * (e.g. `COLRv1` `NotoColorEmoji.ttf` on Android 13+ / HyperOS).
     * Returns `[w, h, left, top, argb...]` using un-premultiplied ARGB_8888 pixels.
     */
    public int[] renderEmoji(final String text, final float sizePx) {
        if (text == null || text.isEmpty() || sizePx <= 0f) {
            return null;
        }
        try {
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setTextSize(sizePx);
            paint.setColor(Color.WHITE);
            paint.setSubpixelText(true);
            Paint.FontMetricsInt fm = paint.getFontMetricsInt();
            float measured = paint.measureText(text);
            int pad = 2;
            int w = Math.max(1, Math.min(256, (int) Math.ceil(measured) + pad * 2));
            int h = Math.max(1, Math.min(256, (fm.descent - fm.ascent) + pad * 2));
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            float drawY = pad - fm.ascent;
            canvas.drawText(text, pad, drawY, paint);
            int[] out = new int[4 + w * h];
            out[0] = w;
            out[1] = h;
            out[2] = -pad;
            out[3] = Math.round(drawY);
            bmp.getPixels(out, 4, w, 0, 0, w, h);
            bmp.recycle();
            return out;
        } catch (Exception e) {
            Log.w(TAG, "renderEmoji failed for " + text, e);
            return null;
        }
    }

    /** Called from Rust via JNI to update the Android MediaSession and notification bar. */
    public void updateMediaState(
            final String title,
            final String artist,
            final String album,
            final String artUrl,
            final long durationMs,
            final long positionMs,
            final boolean playing,
            final boolean buffering,
            final boolean hasTrack
    ) {
        final Context appCtx = getApplicationContext();
        mainHandler.post(() -> MediaPlaybackService.sendUpdate(
                appCtx,
                title,
                artist,
                album,
                artUrl,
                durationMs,
                positionMs,
                playing,
                buffering,
                hasTrack
        ));
    }
}
