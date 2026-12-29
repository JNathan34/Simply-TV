package uk.plexpoint.tvhome;

import android.content.Context;
import android.content.Intent;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.*;
import java.io.*;
import java.util.*;

/** Public app labels and artwork travel inside the TV, never through the PC. */
final class ViewerShelf {
    private static final String ROOT="content://uk.plexpoint.tvhome.viewers/shelf/";
    private static final int MAGIC=0x53545641,MAX=160,LIMIT=1048576,IMAGE=32768;
    final String nonce;
    final Map<String,Item> items=new LinkedHashMap<>();
    ViewerShelf(String nonce){this.nonce=nonce;}
    static final class Item {
        final String real,id,name;
        final Bitmap banner;
        Item(String pkg,String label,Bitmap image){
            real=pkg;id=StoreData.canonical(pkg);banner=image;
            StoreData.Entry brand=StoreData.brand(pkg);
            name=brand==null?label:brand.label;
        }
    }
    static boolean pkg(String id){
        return id.length()<=160&&id.matches("[A-Za-z][A-Za-z0-9_]*(?:[.][A-Za-z][A-Za-z0-9_]*)+")
            &&!StoreData.shop(id)&&!id.equals("uk.plexpoint.tvhome")&&!id.equals("uk.plexpoint.homekey");
    }
    static boolean valid(Uri uri,String mode,int uid){
        if(uid!=2000||uri==null)return false;
        String value=uri.toString();
        if(!value.startsWith(ROOT)||value.length()>26000)return false;
        String[] path=value.substring(ROOT.length()).split("/",-1);
        if(!path[0].matches("[a-f0-9]{32}"))return false;
        if("w".equals(mode))return path.length==1;
        if(!"r".equals(mode)||path.length!=2)return false;
        if("-".equals(path[1]))return true;
        String[] list=path[1].split(",",-1);
        if(list.length>MAX)return false;
        HashSet<String> seen=new HashSet<>();
        for(String id:list)if(!pkg(id)||!seen.add(id))return false;
        return true;
    }
    private static String clean(String text){
        String value=text.replaceAll("[\\p{Cntrl}\\p{Cf}]","").trim();
        return value.isEmpty()||value.length()>100||value.contains("@")?"TV app":value;
    }
    private static byte[] image(PackageManager pm,ActivityInfo activity){
        byte[] empty=new byte[0];
        try{
            StoreData.Entry brand=StoreData.brand(activity.packageName);
            if(brand!=null&&(Arrays.asList(StoreData.POPULAR).contains(brand.mark)||"plezy".equals(brand.mark)))return empty;
            Drawable picture=activity.loadBanner(pm);
            if(picture==null)picture=activity.loadIcon(pm);
            if(picture==null)return empty;
            int w=picture.getIntrinsicWidth(),h=picture.getIntrinsicHeight();
            if(w<=0||h<=0)return empty;
            Bitmap buffer=Bitmap.createBitmap(192,108,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(buffer);canvas.drawColor(0xff25272c);
            float scale=w>1.25f*h?Math.min(192f/w,108f/h):Math.min(86f/w,86f/h);
            int a=Math.round(w*scale*.5f),b=Math.round(h*scale*.5f);
            picture.setBounds(96-a,54-b,96+a,54+b);picture.draw(canvas);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            buffer.compress(Bitmap.CompressFormat.JPEG,90,bytes);buffer.recycle();
            if(bytes.size()<=IMAGE)return bytes.toByteArray();
        }catch(RuntimeException ignored){}
        return empty;
    }
    private static void send(PackageManager pm,String nonce,String list,DataOutputStream out)throws IOException{
        out.writeInt(MAGIC);out.writeUTF(nonce);
        int left=LIMIT;
        Set<String> wanted=new LinkedHashSet<>(Arrays.asList(list.split(",")));
        if(!"-".equals(list))for(String category:new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER,Intent.CATEGORY_LAUNCHER}){
            for(ResolveInfo info:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category),0)){
                ActivityInfo activity=info.activityInfo;
                if(activity==null||!activity.exported||!activity.enabled||!activity.applicationInfo.enabled||
                    StoreData.systemShortcut(activity.packageName)||!wanted.remove(activity.packageName))continue;
                String label=activity.packageName;
                try{label=clean(info.loadLabel(pm).toString());}catch(RuntimeException ignored){}
                byte[] bytes=left>0?image(pm,activity):new byte[0];
                int count=bytes.length>left?0:bytes.length;left-=count;
                out.writeUTF(activity.packageName);out.writeUTF(label);out.writeInt(count);out.write(bytes,0,count);
            }
        }
        out.writeUTF("");
    }
    static ViewerShelf receive(String nonce,DataInputStream in)throws IOException{
        if(in.readInt()!=MAGIC||!nonce.equals(in.readUTF()))throw new IOException();
        ViewerShelf shelf=new ViewerShelf(nonce);
        int left=LIMIT;
        for(int i=0;;i++){
            String real=in.readUTF();
            if(real.isEmpty())break;
            if(i>=MAX||!pkg(real)||StoreData.systemShortcut(real))throw new IOException();
            String name=clean(in.readUTF());int length=in.readInt();
            if(length<0||length>IMAGE||length>left)throw new IOException();
            Bitmap banner=null;
            if(length>0){
                byte[] raw=new byte[length];in.readFully(raw);left-=length;
                BitmapFactory.Options spec=new BitmapFactory.Options();spec.inJustDecodeBounds=true;
                BitmapFactory.decodeByteArray(raw,0,length,spec);
                if(spec.outWidth!=192||spec.outHeight!=108)throw new IOException();
                spec.inJustDecodeBounds=false;spec.inPreferredConfig=Bitmap.Config.RGB_565;
                banner=BitmapFactory.decodeByteArray(raw,0,length,spec);
            }
            Item item=new Item(real,name,banner);
            if(!shelf.items.containsKey(item.id)||item.id.equals(real))shelf.items.put(item.id,item);
        }
        if(in.read()!=-1)throw new IOException();
        return shelf;
    }
    static ParcelFileDescriptor pipe(Context ctx,Uri uri,String mode)throws FileNotFoundException{
        String nonce=uri.getPathSegments().get(1);
        boolean read="r".equals(mode);
        try{
            ParcelFileDescriptor[] pair=ParcelFileDescriptor.createPipe();
            new Thread(()->{
                try{
                    if(read){
                        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(
                            new ParcelFileDescriptor.AutoCloseOutputStream(pair[1])))){
                            send(ctx.getPackageManager(),nonce,uri.getPathSegments().get(2),out);
                        }
                    }else{
                        try(DataInputStream in=new DataInputStream(new BufferedInputStream(
                            new ParcelFileDescriptor.AutoCloseInputStream(pair[0])))){
                            ViewerLink.accept(receive(nonce,in));
                        }
                    }
                }catch(IOException|RuntimeException ignored){}
            },"TV app list").start();
            return pair[read?0:1];
        }catch(IOException e){throw new FileNotFoundException();}
    }
}
