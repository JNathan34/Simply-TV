package uk.plexpoint.tvhome;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

/** Only the explicitly granted package installer may read the verified file. */
public final class UpdateFile extends ContentProvider {
    static final Uri URI=Uri.parse("content://"+UpdateMeta.PACKAGE+".updates/Simply-TV.apk");
    static final String APK="application/vnd.android.package-archive";
    static File file(Context context){return new File(context.getCacheDir(),"update-ready.apk");}
    public boolean onCreate(){return true;}
    @Override public String getType(Uri uri){return URI.equals(uri)?APK:null;}
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        File f=file(getContext());
        if(!URI.equals(uri)||!"r".equals(mode)||!f.isFile())throw new FileNotFoundException();
        return ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order){
        if(!URI.equals(uri))return null;
        if(projection==null)projection=new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
        MatrixCursor data=new MatrixCursor(projection);
        MatrixCursor.RowBuilder r=data.newRow();
        for(String col:projection){
            if(OpenableColumns.DISPLAY_NAME.equals(col))r.add("Simply-TV.apk");
            else if(OpenableColumns.SIZE.equals(col))r.add(file(getContext()).length());
            else r.add(null);
        }
        return data;
    }
    public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    public int delete(Uri u,String a,String[] b){throw new UnsupportedOperationException();}
    public int update(Uri u,ContentValues v,String a,String[] b){throw new UnsupportedOperationException();}
}
