package io.github.treefinderer.weather;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * The files of a made-up file manager, and what {@link OtherApp} was given. It answers what the app asks of a document. In Java,
 * because the tests' APK has no Kotlin library for a process of its own.
 */
public class OtherAppFiles extends ContentProvider {
    static Bundle received = new Bundle();

    private File file(Uri uri) {
        return new File(getContext().getCacheDir(), uri.getLastPathSegment());
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        // Can be read, but not written.
        if (uri.getLastPathSegment().startsWith("locked") && mode.contains("w")) throw new FileNotFoundException("Made up");
        // Takes a little, and then no more.
        if (uri.getLastPathSegment().startsWith("full") && mode.contains("w")) return full(uri);
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.parseMode(mode));
    }

    private ParcelFileDescriptor full(Uri uri) throws FileNotFoundException {
        try (FileOutputStream out = new FileOutputStream(file(uri))) {
            out.write(1);
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            pipe[0].close();
            return pipe[1];
        } catch (IOException e) {
            throw new FileNotFoundException("Made up");
        }
    }

    @Override
    public Bundle call(String method, String name, Bundle extras) {
        Bundle reply = new Bundle();
        switch (method) {
            case "create":
                try {
                    new File(getContext().getCacheDir(), name).createNewFile();
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
                break;
            case "fill":
                try (FileOutputStream out = new FileOutputStream(new File(getContext().getCacheDir(), name))) {
                    out.write(extras.getByteArray("bytes"));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
                break;
            case "exists":
                reply.putBoolean("exists", new File(getContext().getCacheDir(), name).exists());
                break;
            case "received":
                reply = received;
                received = new Bundle();
                break;
            case "read":
                // Whether this app may still read an address it was given earlier.
                reply.putInt("size", OtherApp.read(getContext(), Uri.parse(name)));
                break;
            default:
                // DocumentsContract.deleteDocument
                Uri uri = extras.getParcelable("uri");
                file(uri).delete();
        }
        return reply;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] columns, String where, String[] values, String order) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return "image/png";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String where, String[] values) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String where, String[] args) {
        return 0;
    }
}
