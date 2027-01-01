package com.mystify.app;

import android.app.NativeActivity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.util.Log;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Locale;
import java.util.UUID;

public final class MainActivity extends NativeActivity {
    private static final String TAG = "MystifyFolderPicker";
    private static final int REQUEST_MUSIC_FOLDER = 7401;

    private static native void onFolderPicked(String path);

    public void requestFolderPicker() {
        runOnUiThread(() -> {
            try {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                startActivityForResult(intent, REQUEST_MUSIC_FOLDER);
            } catch (Exception error) {
                Log.e(TAG, "Unable to launch Android folder picker", error);
                onFolderPicked("");
            }
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_MUSIC_FOLDER) return;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            onFolderPicked("");
            return;
        }

        Uri treeUri = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(
                    treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException error) {
            Log.w(TAG, "Could not persist folder permission; copying while access is active", error);
        }

        new Thread(() -> {
            File destination = new File(getFilesDir(), "local-music/" + UUID.randomUUID());
            try {
                if (!destination.mkdirs() && !destination.isDirectory()) {
                    throw new IllegalStateException("Could not create local music folder");
                }
                String rootId = DocumentsContract.getTreeDocumentId(treeUri);
                int copiedFiles = copyChildren(treeUri, rootId, destination);
                if (copiedFiles == 0) {
                    throw new IllegalStateException("No supported audio files were found in the selected folder");
                }
                onFolderPicked(destination.getAbsolutePath());
                showImportMessage("Found " + copiedFiles + " audio files. Adding them to Mystify...");
            } catch (Exception error) {
                Log.e(TAG, "Could not copy selected music folder", error);
                deleteRecursively(destination);
                showImportMessage("Couldn't import this folder: " + error.getMessage());
                onFolderPicked("");
            }
        }, "MystifyFolderImport").start();
    }

    private int copyChildren(Uri treeUri, String parentId, File destination) throws Exception {
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId);
        String[] columns = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };
        int copiedFiles = 0;
        try (Cursor cursor = getContentResolver().query(childrenUri, columns, null, null, null)) {
            if (cursor == null) throw new IllegalStateException("Folder contents are unavailable");
            int idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID);
            int nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
            int typeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE);
            while (cursor.moveToNext()) {
                String documentId = cursor.getString(idColumn);
                String name = safeName(cursor.getString(nameColumn));
                String mimeType = cursor.getString(typeColumn);
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mimeType)) {
                    File child = new File(destination, name);
                    if (!child.mkdirs() && !child.isDirectory()) continue;
                    copiedFiles += copyChildren(treeUri, documentId, child);
                } else if (isAudioFile(name)) {
                    Uri documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId);
                    File output = new File(destination, name);
                    int suffix = 1;
                    while (output.exists()) {
                        String stem = name;
                        int dot = name.lastIndexOf('.');
                        if (dot > 0) stem = name.substring(0, dot);
                        String extension = dot > 0 ? name.substring(dot) : "";
                        output = new File(destination, stem + " (" + suffix++ + ")" + extension);
                    }
                    try (InputStream input = getContentResolver().openInputStream(documentUri);
                         FileOutputStream stream = new FileOutputStream(output)) {
                        if (input == null) throw new IllegalStateException("Cannot read " + name);
                        byte[] buffer = new byte[64 * 1024];
                        int count;
                        while ((count = input.read(buffer)) != -1) stream.write(buffer, 0, count);
                    }
                    copiedFiles++;
                }
            }
        }
        return copiedFiles;
    }

    private void showImportMessage(String message) {
        runOnUiThread(() -> Toast.makeText(this, message, Toast.LENGTH_LONG).show());
    }

    private static String safeName(String name) {
        if (name == null || name.trim().isEmpty()) return "Music";
        return name.replace('/', '_').replace('\\', '_').replace('\0', '_');
    }

    private static boolean isAudioFile(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0) return false;
        String extension = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        return extension.equals("mp3") || extension.equals("flac")
                || extension.equals("ogg") || extension.equals("oga")
                || extension.equals("wav") || extension.equals("m4a")
                || extension.equals("aac");
    }

    private static void deleteRecursively(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteRecursively(child);
        file.delete();
    }
}
