package th.co.harngun;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/**
 * Lightweight zero-dependency ContentProvider for temporary camera receipt captures
 * stored under {@code cacheDir/receipts/}. Avoids pulling in androidx.core.
 */
public class ReceiptProvider extends ContentProvider {
  static final String AUTHORITY = "th.co.harngun.receiptprovider";

  static File receiptsDir(Context c) {
    File dir = new File(c.getCacheDir(), "receipts");
    if (!dir.exists()) dir.mkdirs();
    return dir;
  }

  static File prepareCaptureFile(Context c) throws IOException {
    File dir = receiptsDir(c);
    // Clean up stale temporary camera files older than 2 hours.
    long cutoff = System.currentTimeMillis() - 2L * 3600L * 1000L;
    File[] old = dir.listFiles();
    if (old != null) {
      for (File f : old) {
        if (f.isFile() && f.lastModified() < cutoff) f.delete();
      }
    }
    File out = new File(dir, "cap_" + System.currentTimeMillis() + ".jpg");
    if (!out.exists() && !out.createNewFile()) {
      throw new IOException("Cannot create capture file");
    }
    return out;
  }

  static Uri uriForFile(Context c, File f) {
    return new Uri.Builder()
        .scheme("content")
        .authority(AUTHORITY)
        .appendPath(f.getName())
        .build();
  }

  private File resolveFile(Uri uri) throws FileNotFoundException {
    Context c = getContext();
    if (c == null || uri == null) throw new FileNotFoundException("Missing context or uri");
    String name = uri.getLastPathSegment();
    if (name == null || !name.matches("[A-Za-z0-9._-]{1,80}") || name.contains("..")) {
      throw new FileNotFoundException("Invalid receipt file name");
    }
    File dir = receiptsDir(c);
    File target = new File(dir, name);
    try {
      String dirPath = dir.getCanonicalPath() + File.separator;
      if (!target.getCanonicalPath().startsWith(dirPath)) {
        throw new FileNotFoundException("Path outside receipts cache");
      }
    } catch (IOException e) {
      throw new FileNotFoundException("Canonical path check failed");
    }
    return target;
  }

  @Override
  public boolean onCreate() {
    return true;
  }

  @Override
  public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
    File f = resolveFile(uri);
    int parsedMode = ParcelFileDescriptor.parseMode(mode == null ? "r" : mode);
    if ((parsedMode & ParcelFileDescriptor.MODE_WRITE_ONLY) != 0
        || (parsedMode & ParcelFileDescriptor.MODE_READ_WRITE) != 0) {
      File parent = f.getParentFile();
      if (parent != null && !parent.exists()) parent.mkdirs();
    }
    return ParcelFileDescriptor.open(f, parsedMode);
  }

  @Override
  public Cursor query(
      Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
    File f;
    try {
      f = resolveFile(uri);
    } catch (FileNotFoundException e) {
      return null;
    }
    String[] cols =
        projection != null && projection.length > 0
            ? projection
            : new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
    MatrixCursor cursor = new MatrixCursor(cols, 1);
    Object[] row = new Object[cols.length];
    for (int i = 0; i < cols.length; i++) {
      if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
      else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
    }
    cursor.addRow(row);
    return cursor;
  }

  @Override
  public String getType(Uri uri) {
    return "image/jpeg";
  }

  @Override
  public Uri insert(Uri uri, ContentValues values) {
    return null;
  }

  @Override
  public int delete(Uri uri, String selection, String[] selectionArgs) {
    try {
      return resolveFile(uri).delete() ? 1 : 0;
    } catch (FileNotFoundException e) {
      return 0;
    }
  }

  @Override
  public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
    return 0;
  }
}
