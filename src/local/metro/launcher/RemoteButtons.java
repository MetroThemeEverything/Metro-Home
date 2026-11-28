package local.metro.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.view.KeyEvent;

/** Shared local mappings for the Onn branded remote. No app monitoring or network. */
final class RemoteButtons {
    static final String ORIGINAL="original", NONE="none";
    static final String[] NAMES={"YouTube","Netflix","Disney+","Paramount+"};
    static final String[] ORIGINAL_PACKAGES={"com.google.android.youtube.tv","com.netflix.ninja","com.disney.disneyplus","com.cbs.ott"};
    static final int[] KEYS={KeyEvent.KEYCODE_BUTTON_3,KeyEvent.KEYCODE_BUTTON_4,KeyEvent.KEYCODE_BUTTON_9,KeyEvent.KEYCODE_BUTTON_10};
    static int index(int key){for(int i=0;i<KEYS.length;i++)if(KEYS[i]==key)return i;return -1;}
    private static SharedPreferences prefs(Context context){return context.getSharedPreferences("tiles",Context.MODE_PRIVATE);}
    static Intent launchIntent(Context context,String pkg){
        Intent intent=context.getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
        return intent!=null?intent:context.getPackageManager().getLaunchIntentForPackage(pkg);
    }
    static String target(Context context,int button){
        String initial=button==0 && launchIntent(context,"org.smarttube.stable")!=null?"org.smarttube.stable":ORIGINAL;
        return prefs(context).getString("remote."+button,initial);
    }
    static void assign(Context context,int button,String target){prefs(context).edit().putString("remote."+button,target).apply();}
    static void reset(Context context){SharedPreferences.Editor edit=prefs(context).edit();for(int i=0;i<KEYS.length;i++)edit.remove("remote."+i);edit.apply();}
    static String description(Context context,int button){
        String target=target(context,button);if(ORIGINAL.equals(target))return NAMES[button]+" (original)";if(NONE.equals(target))return "do nothing";
        try{return context.getPackageManager().getApplicationLabel(context.getPackageManager().getApplicationInfo(target,0)).toString();}
        catch(PackageManager.NameNotFoundException e){return "app unavailable";}
    }
    /** False preserves the original action, including when the assigned app was removed. */
    static boolean perform(Context context,int key){
        int button=index(key);if(button<0)return false;String target=target(context,button);
        if(ORIGINAL.equals(target))return false;if(NONE.equals(target))return true;
        Intent intent=launchIntent(context,target);if(intent==null)return false;
        try{intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);context.startActivity(intent);return true;}
        catch(RuntimeException e){return false;}
    }
}
