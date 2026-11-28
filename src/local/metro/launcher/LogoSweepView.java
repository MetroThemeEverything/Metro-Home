package local.metro.launcher;

import android.animation.ValueAnimator;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.Canvas;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import java.util.Random;

/** Large logo with two translucent echoes, slowly sweeping inside its tile. */
final class LogoSweepView extends View {
    private final Drawable artwork;
    private final boolean motion;
    private boolean active=true,faceVisible=true;
    private ValueAnimator sweep;
    private float phase=.5f;
    private final Random random=new Random();
    private boolean towardRight,waiting;
    private boolean hasSlot;
    private static int activeSweeps;
    private static final int MAX_SWEEPS=3;
    private final Runnable nextSweep=()->{waiting=false;if(canAnimate())beginSweep();};
    private static final float[] OFFSETS={-.90f,.90f,0};
    private static final int[] ALPHAS={33,20,214};

    LogoSweepView(Context context,String pkg,Drawable fallback,boolean animate){
        super(context);motion=animate;artwork=artwork(context,pkg,fallback);towardRight=random.nextBoolean();if(animate)phase=.2f+random.nextFloat()*.6f;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);setWillNotDraw(false);
    }
    private static Drawable artwork(Context context,String pkg,Drawable fallback){
        String name=null;
        if("com.netflix.ninja".equals(pkg))name="netflix";
        else if("com.spotify.tv.android".equals(pkg))name="spotify";
        else if("com.plexapp.android".equals(pkg))name="plex";
        else if("com.amazon.amazonvideo.livingroom".equals(pkg))name="primevideo";
        else if("tv.twitch.android.app".equals(pkg))name="twitch";
        else if("com.goodtoolapps.zeus".equals(pkg))name="browser";
        if(name!=null){int id=context.getResources().getIdentifier("logo_"+name,"drawable",context.getPackageName());if(id!=0)return context.getResources().getDrawable(id,context.getTheme());}
        if(fallback instanceof AdaptiveIconDrawable)return ((AdaptiveIconDrawable)fallback).getForeground();
        try{android.content.res.Resources resources=context.getPackageManager().getResourcesForApplication(pkg);
            for(String candidate:new String[]{"ic_launcher_foreground","ic_launcher_monochrome"}){int id=resources.getIdentifier(candidate,"drawable",pkg);if(id!=0)return resources.getDrawable(id,null);}
        }catch(PackageManager.NameNotFoundException|RuntimeException ignored){}
        return fallback;
    }
    @Override protected void onSizeChanged(int width,int height,int oldWidth,int oldHeight){
        super.onSizeChanged(width,height,oldWidth,oldHeight);invalidate();start();
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);int size=Math.max(1,Math.round(Math.min(getWidth(),getHeight())*.88f));
        float travel=Math.min(getWidth()*.20f,getHeight()*.45f),x=(getWidth()-size)/2f+(phase-.5f)*2*travel,y=(getHeight()-size)/2f;
        canvas.save();canvas.clipRect(0,0,getWidth(),getHeight());artwork.setBounds(0,0,size,size);
        for(int i=0;i<OFFSETS.length;i++){canvas.save();canvas.translate(x+OFFSETS[i]*size,y);int layer=canvas.saveLayerAlpha(0,0,size,size,ALPHAS[i]);artwork.draw(canvas);canvas.restoreToCount(layer);canvas.restore();}
        canvas.restore();
    }
    void setActive(boolean enabled){active=enabled;if(enabled)start();else stop();}
    void setFaceVisible(boolean visible){faceVisible=visible;if(visible)start();else stop();}
    private void start(){
        if(sweep!=null || waiting || !canAnimate())return;
        schedule(1000+random.nextInt(10000));
    }
    private boolean canAnimate(){return motion && active && faceVisible && isAttachedToWindow() && getWindowVisibility()==View.VISIBLE && getWidth()>0 && ValueAnimator.areAnimatorsEnabled();}
    private void schedule(long delay){if(!canAnimate())return;waiting=true;postDelayed(nextSweep,delay);}
    private void beginSweep(){
        if(activeSweeps>=MAX_SWEEPS){schedule(1000+random.nextInt(3001));return;}
        activeSweeps++;hasSlot=true;
        float target=towardRight?1:0;
        if(Math.abs(target-phase)<.01f){towardRight=!towardRight;target=towardRight?1:0;}
        sweep=ValueAnimator.ofFloat(phase,target);sweep.setDuration(Math.max(5000,Math.round((20000+random.nextInt(12001))*Math.abs(target-phase))));sweep.setInterpolator(new AccelerateDecelerateInterpolator());
        sweep.addUpdateListener(animation->{phase=(float)animation.getAnimatedValue();invalidate();});
        sweep.addListener(new AnimatorListenerAdapter(){@Override public void onAnimationEnd(Animator animation){if(sweep!=animation)return;sweep=null;releaseSlot();towardRight=!towardRight;schedule(4000+random.nextInt(12001));}});
        sweep.start();
    }
    private void releaseSlot(){if(hasSlot){hasSlot=false;activeSweeps--;}}
    private void stop(){removeCallbacks(nextSweep);waiting=false;ValueAnimator current=sweep;sweep=null;if(current!=null)current.cancel();releaseSlot();}
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();start();}
    @Override protected void onDetachedFromWindow(){stop();super.onDetachedFromWindow();}
    @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);if(visibility==View.VISIBLE)start();else stop();}
}
