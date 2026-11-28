package local.metro.launcher;

import android.service.notification.NotificationListenerService;
import android.content.ComponentName;
import android.media.MediaMetadata;
import android.graphics.Bitmap;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/** Android requires a bound notification listener to read active media sessions.
 * No notification payload callbacks are implemented, stored, or transmitted. */
public final class NowPlayingService extends NotificationListenerService {
    public static final class Snapshot {
        public final MediaMetadata metadata; public final int state; public final boolean active;
        Snapshot(MediaMetadata m,int s,boolean a){metadata=m;state=s;active=a;}
    }
    private static final LinkedHashMap<String,Snapshot> snapshots=new LinkedHashMap<>();
    private static final CopyOnWriteArrayList<Runnable> observers=new CopyOnWriteArrayList<>();
    public static synchronized Snapshot snapshot(String pkg){return snapshots.get(pkg);}
    public static void observe(Runnable observer){observers.addIfAbsent(observer);}
    public static void unobserve(Runnable observer){observers.remove(observer);}
    private static void notifyObservers(){for(Runnable r:observers)r.run();}
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final LinkedHashMap<MediaController,MediaController.Callback> bindings=new LinkedHashMap<>();
    private MediaSessionManager manager;
    private final MediaSessionManager.OnActiveSessionsChangedListener listener=this::attach;
    @Override public void onListenerConnected(){
        super.onListenerConnected();if(manager!=null)stop();manager=(MediaSessionManager)getSystemService(MEDIA_SESSION_SERVICE);
        try{ComponentName component=new ComponentName(this,NowPlayingService.class);manager.addOnActiveSessionsChangedListener(listener,component,handler);attach(manager.getActiveSessions(component));}catch(SecurityException ignored){}
    }
    private void attach(List<MediaController> controllers){
        for(Map.Entry<MediaController,MediaController.Callback> entry:bindings.entrySet())entry.getKey().unregisterCallback(entry.getValue());bindings.clear();
        synchronized(NowPlayingService.class){for(Map.Entry<String,Snapshot> entry:snapshots.entrySet()){Snapshot old=entry.getValue();entry.setValue(new Snapshot(old.metadata,old.state,false));}}
        if(controllers!=null)for(MediaController controller:controllers){MediaController.Callback callback=new MediaController.Callback(){
            @Override public void onMetadataChanged(MediaMetadata m){capture(controller);}
            @Override public void onPlaybackStateChanged(PlaybackState s){capture(controller);}
            @Override public void onSessionDestroyed(){synchronized(NowPlayingService.class){Snapshot old=snapshots.get(controller.getPackageName());if(old!=null)snapshots.put(controller.getPackageName(),new Snapshot(old.metadata,old.state,false));}notifyObservers();}
        };bindings.put(controller,callback);controller.registerCallback(callback,handler);capture(controller);}
        notifyObservers();
    }
    private void capture(MediaController controller){
        MediaMetadata metadata=controller.getMetadata();PlaybackState state=controller.getPlaybackState();String pkg=controller.getPackageName();
        synchronized(NowPlayingService.class){Snapshot old=snapshots.get(pkg);if(metadata==null && old!=null)metadata=old.metadata;if(metadata==null)return;
            int status=state==null?PlaybackState.STATE_NONE:state.getState();boolean active=status==PlaybackState.STATE_PLAYING || status==PlaybackState.STATE_PAUSED || status==PlaybackState.STATE_BUFFERING || status==PlaybackState.STATE_CONNECTING;
            snapshots.remove(pkg);snapshots.put(pkg,new Snapshot(compact(metadata),status,active));
            while(snapshots.size()>6)snapshots.remove(snapshots.keySet().iterator().next());}
        notifyObservers();
    }
    private static MediaMetadata compact(MediaMetadata source){
        MediaMetadata.Builder result=new MediaMetadata.Builder();
        for(String key:new String[]{MediaMetadata.METADATA_KEY_TITLE,MediaMetadata.METADATA_KEY_ARTIST,MediaMetadata.METADATA_KEY_ALBUM,MediaMetadata.METADATA_KEY_DISPLAY_TITLE,MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION}){CharSequence text=source.getText(key);if(text!=null)result.putText(key,text);}
        result.putLong(MediaMetadata.METADATA_KEY_DURATION,source.getLong(MediaMetadata.METADATA_KEY_DURATION));
        Bitmap art=source.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);if(art==null)art=source.getBitmap(MediaMetadata.METADATA_KEY_ART);if(art==null)art=source.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        if(art!=null && !art.isRecycled()){int edge=Math.max(art.getWidth(),art.getHeight());if(edge>320){float scale=320f/edge;art=Bitmap.createScaledBitmap(art,Math.max(1,Math.round(art.getWidth()*scale)),Math.max(1,Math.round(art.getHeight()*scale)),true);}result.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART,art);}
        return result.build();
    }
    @Override public void onListenerDisconnected(){stop();super.onListenerDisconnected();}
    @Override public void onDestroy(){stop();super.onDestroy();}
    private void stop(){if(manager!=null)manager.removeOnActiveSessionsChangedListener(listener);for(Map.Entry<MediaController,MediaController.Callback> entry:bindings.entrySet())entry.getKey().unregisterCallback(entry.getValue());bindings.clear();synchronized(NowPlayingService.class){snapshots.clear();}notifyObservers();}
}
