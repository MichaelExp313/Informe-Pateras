package com.informepatera.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Da acceso temporal a archivos de la carpeta privada de la app (fotos de la cámara
 * y archivos que se comparten), solo a la app a la que se le concede permiso.
 * content://com.informepatera.app.files/<carpeta>/<archivo>
 */
public class FilesProvider extends ContentProvider {

    static Uri uriFor(File f) {
        return new Uri.Builder().scheme("content").authority(MainActivity.AUTH)
                .appendPath(f.getParentFile().getName()).appendPath(f.getName()).build();
    }

    private File fileFor(Uri u) throws FileNotFoundException {
        if (u.getPathSegments().size() != 2) throw new FileNotFoundException(u.toString());
        String dir = u.getPathSegments().get(0), name = u.getPathSegments().get(1);
        if (!("camara".equals(dir) || "compartir".equals(dir)) || name.contains("/") || name.contains(".."))
            throw new FileNotFoundException(u.toString());
        return new File(new File(getContext().getCacheDir(), dir), name);
    }

    @Override
    public boolean onCreate() { return true; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = fileFor(uri);
        int m = mode.contains("w")
                ? ParcelFileDescriptor.MODE_READ_WRITE | ParcelFileDescriptor.MODE_CREATE
                        | (mode.contains("t") ? ParcelFileDescriptor.MODE_TRUNCATE : 0)
                : ParcelFileDescriptor.MODE_READ_ONLY;
        f.getParentFile().mkdirs();
        return ParcelFileDescriptor.open(f, m);
    }

    @Override
    public String getType(Uri uri) {
        String n = uri.getLastPathSegment() == null ? "" : uri.getLastPathSegment().toLowerCase();
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
        if (n.endsWith(".zip")) return "application/zip";
        return MainActivity.mime(n);
    }

    @Override
    public Cursor query(Uri uri, String[] proj, String sel, String[] args, String sort) {
        File f;
        try { f = fileFor(uri); } catch (FileNotFoundException e) { return null; }
        String[] cols = proj != null ? proj : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(cols);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
        }
        c.addRow(row);
        return c;
    }

    @Override
    public Uri insert(Uri uri, ContentValues v) { throw new UnsupportedOperationException(); }

    @Override
    public int delete(Uri uri, String s, String[] a) { return 0; }

    @Override
    public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
