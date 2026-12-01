package xyz.dlz10.herstore;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;
/** Read-only APK sharing, limited to the private verified directory. */
public final class ApkProvider extends ContentProvider {
 public boolean onCreate(){return true;}
 private File resolve(Uri uri) throws FileNotFoundException {try{String n=uri.getLastPathSegment();if(n==null||!n.matches("[a-z0-9_-]+\\.apk"))throw new Exception();File root=new File(getContext().getFilesDir(),"verified").getCanonicalFile(),f=new File(root,n).getCanonicalFile();if(!f.getParentFile().equals(root)||!f.isFile())throw new Exception();return f;}catch(Exception ignored){throw new FileNotFoundException("APK недоступен");}}
 public String getType(Uri uri){return "application/vnd.android.package-archive";}
 public ParcelFileDescriptor openFile(Uri uri,String mode) throws FileNotFoundException{if(!mode.equals("r"))throw new FileNotFoundException("Read only");return ParcelFileDescriptor.open(resolve(uri),ParcelFileDescriptor.MODE_READ_ONLY);}
 public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order){try{File f=resolve(uri);String[] columns=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;MatrixCursor cursor=new MatrixCursor(columns);Object[] row=new Object[columns.length];for(int i=0;i<columns.length;i++)row[i]=columns[i].equals(OpenableColumns.SIZE)?f.length():columns[i].equals(OpenableColumns.DISPLAY_NAME)?f.getName():null;cursor.addRow(row);return cursor;}catch(Exception ignored){return null;}}
 public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException();}public int delete(Uri uri,String selection,String[] args){throw new UnsupportedOperationException();}public int update(Uri uri,ContentValues values,String selection,String[] args){throw new UnsupportedOperationException();}
}
