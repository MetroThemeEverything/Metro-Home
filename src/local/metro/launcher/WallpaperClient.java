package local.metro.launcher;
import android.content.*;
import android.os.*;
import android.graphics.BitmapFactory;
import org.json.*;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;

/** User-selected Bing or a bundled, license-checked Commons catalog. No account or analytics. */
final class WallpaperClient {
    private static WallpaperClient instance;
    static synchronized WallpaperClient get(Context c){if(instance==null)instance=new WallpaperClient(c.getApplicationContext());return instance;}
    private final Context context;private final SharedPreferences prefs;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();private final Handler main=new Handler(Looper.getMainLooper());
    private boolean busy;private long attempted;volatile String error;
    private WallpaperClient(Context c){context=c;prefs=c.getSharedPreferences("tiles",Context.MODE_PRIVATE);}
    synchronized void refresh(boolean force,Runnable callback){
        int source=prefs.getInt("photo",0);
        if(!prefs.getBoolean("onlineWallpaperEnabled",false) || !prefs.getBoolean("wallpaper",true) || (source!=3 && source!=4) || prefs.getString("photoUri",null)!=null || busy)return;
        final String date=source+":"+new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(new Date());long now=System.currentTimeMillis();
        if(!force && (date.equals(prefs.getString("wallpaperDate","")) || now-attempted<15*60*1000L))return;busy=true;attempted=now;
        worker.execute(()->{try{
            String address,credit;
            if(source==3){
                byte[] json=download("https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=1&mkt=en-US",131072);
                JSONObject item=new JSONObject(new String(json,java.nio.charset.StandardCharsets.UTF_8)).getJSONArray("images").getJSONObject(0);
                String base=item.getString("urlbase");if(!base.matches("/th\\?id=OHR\\.[A-Za-z0-9_.-]+"))throw new IOException("Unexpected wallpaper URL");
                address="https://www.bing.com"+base+"_1920x1080.jpg";
                credit=item.optString("copyright","Microsoft Bing daily wallpaper")+"\n"+item.optString("copyrightlink","");
            }else{
                int resource=context.getResources().getIdentifier("wallpaper_catalog","raw",context.getPackageName());
                if(resource==0)throw new IOException("Catalog unavailable");byte[] json;
                try(InputStream in=context.getResources().openRawResource(resource)){json=read(in,131072);}
                JSONArray entries=new JSONArray(new String(json,java.nio.charset.StandardCharsets.UTF_8));if(entries.length()==0)throw new IOException("Empty catalog");
                int index=(int)Math.floorMod(java.time.LocalDate.now().toEpochDay(),(long)entries.length());JSONObject item=entries.getJSONObject(index);
                if(!"CC0 1.0".equals(item.getString("license")))throw new IOException("Unsupported catalog license");
                address=item.getString("url");credit=item.getString("title")+"\nAuthor: "+item.getString("author")+"\n"+item.getString("license")+"\n"+item.getString("licenseUrl")+"\nSource: "+item.getString("source")+"\nDisplayed cropped to fit the screen.";
            }
            byte[] photo=download(address,10000000);BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(photo,0,photo.length,bounds);
            if(bounds.outWidth<=0 || bounds.outHeight<=0 || bounds.outWidth>16000 || bounds.outHeight>16000)throw new IOException("Invalid image");
            if(prefs.getInt("photo",0)!=source || !prefs.getBoolean("onlineWallpaperEnabled",false))return;
            File folder=context.getExternalFilesDir("wallpapers");if(folder==null || !folder.isDirectory() && !folder.mkdirs())throw new IOException("Wallpaper storage unavailable");
            File temp=new File(folder,"daily.download"),target=new File(folder,"daily.jpg");try(FileOutputStream stream=new FileOutputStream(temp)){stream.write(photo);stream.getFD().sync();}if(!temp.renameTo(target))throw new IOException("Could not save wallpaper");
            try(FileOutputStream stream=new FileOutputStream(new File(folder,"daily-credit.txt"))){stream.write(credit.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
            prefs.edit().putString("wallpaperDate",date).apply();error=null;
        }catch(IOException|JSONException e){error="Wallpaper update unavailable; showing cached or bundled image";}finally{synchronized(this){busy=false;}main.post(callback);}});
    }
    private static byte[] read(InputStream in,int limit)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] block=new byte[8192];int count;
        while((count=in.read(block))!=-1){if(out.size()+count>limit)throw new IOException("Unexpected download size");out.write(block,0,count);}return out.toByteArray();
    }
    private byte[] download(String address,int limit)throws IOException{
        URL url=new URL(address);String host=url.getHost();
        if(!"https".equals(url.getProtocol()) || !("www.bing.com".equals(host)||"upload.wikimedia.org".equals(host)||"thumb.wikimedia.org".equals(host)))throw new IOException("Unsupported wallpaper host");
        HttpsURLConnection connection=(HttpsURLConnection)url.openConnection();connection.setConnectTimeout(10000);connection.setReadTimeout(15000);connection.setInstanceFollowRedirects(false);connection.setUseCaches(false);connection.setRequestProperty("User-Agent","MetroHome/1.6 (Android TV; personal wallpaper display)");
        try{if(connection.getResponseCode()!=200)throw new IOException("Wallpaper provider unavailable");try(InputStream in=connection.getInputStream()){return read(in,limit);}}finally{connection.disconnect();}
    }
}
