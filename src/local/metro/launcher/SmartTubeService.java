package local.metro.launcher;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import java.util.HashSet;
import java.util.Set;

/** Receives only configured remote key presses; does not inspect other apps. */
public final class SmartTubeService extends AccessibilityService {
    private final Set<Integer> handled=new HashSet<>();
    @Override protected boolean onKeyEvent(KeyEvent event) {
        int key=event.getKeyCode();
        if(key!=KeyEvent.KEYCODE_GUIDE && RemoteButtons.index(key)<0)return false;
        if(event.getAction()==KeyEvent.ACTION_UP)return handled.remove(key);
        if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
        if(event.getRepeatCount()>0 || handled.contains(key))return handled.contains(key);
        boolean consumed;
        if(key==KeyEvent.KEYCODE_GUIDE){
            Intent menu=new Intent(this,MainActivity.class).putExtra("show_appearance",true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
            try{startActivity(menu);consumed=true;}catch(RuntimeException e){consumed=false;}
        }else{
            consumed=RemoteButtons.perform(this,key);
        }
        if(consumed)handled.add(key);return consumed;
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        // Key-only service. Normal app launches are never redirected.
    }
    @Override public void onInterrupt() {handled.clear();}
    @Override public void onDestroy(){handled.clear();super.onDestroy();}
}
