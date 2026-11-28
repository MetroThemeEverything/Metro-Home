package local.metro.launcher;

import android.animation.*;
import android.graphics.Rect;
import android.view.View;
import android.view.animation.AccelerateInterpolator;
import java.util.*;

/** A short, cancellable native 3D exit transition for visible app tiles. */
final class TurnstileTransition {
    private static final class State {
        final View view;final float alpha,rotation,pivotX,pivotY,camera;
        State(View v){view=v;alpha=v.getAlpha();rotation=v.getRotationY();pivotX=v.getPivotX();pivotY=v.getPivotY();camera=v.getCameraDistance();}
        void restore(){view.setAlpha(alpha);view.setRotationY(rotation);view.setPivotX(pivotX);view.setPivotY(pivotY);view.setCameraDistance(camera);}
    }
    private final List<State> states=new ArrayList<>();
    private AnimatorSet animation;private boolean cancelled,finished;
    boolean isRunning(){return !cancelled && !finished;}
    static TurnstileTransition start(Collection<View> candidates,View selected,Runnable launch){
        LinkedHashSet<View> visible=new LinkedHashSet<>();Rect bounds=new Rect();
        for(View view:candidates)if(view!=null && view.isShown() && view.getWidth()>0 && view.getHeight()>0 && view.getGlobalVisibleRect(bounds))visible.add(view);
        if(selected!=null && selected.isShown() && selected.getWidth()>0 && selected.getGlobalVisibleRect(bounds))visible.add(selected);
        if(visible.isEmpty())return null;
        List<View> ordered=new ArrayList<>(visible);
        ordered.sort((a,b)->{int[] aa=new int[2],bb=new int[2];a.getLocationOnScreen(aa);b.getLocationOnScreen(bb);int row=Integer.compare(aa[1]/60,bb[1]/60);return row!=0?row:Integer.compare(aa[0],bb[0]);});
        TurnstileTransition transition=new TurnstileTransition();List<Animator> animations=new ArrayList<>();int index=0;
        for(View view:ordered){
            State state=new State(view);transition.states.add(state);
            view.setPivotX(0);view.setPivotY(view.getHeight()/2f);view.setCameraDistance(5000*view.getResources().getDisplayMetrics().density);
            long delay=view==selected?0:Math.min(120,18L*index++);
            ObjectAnimator rotate=ObjectAnimator.ofFloat(view,View.ROTATION_Y,state.rotation,-88f);rotate.setDuration(260);rotate.setInterpolator(new AccelerateInterpolator(1.15f));
            ObjectAnimator fade=ObjectAnimator.ofFloat(view,View.ALPHA,state.alpha,0f);fade.setDuration(110);fade.setStartDelay(150);
            AnimatorSet tile=new AnimatorSet();tile.playTogether(rotate,fade);tile.setStartDelay(delay);animations.add(tile);
        }
        transition.animation=new AnimatorSet();transition.animation.playTogether(animations);
        transition.animation.addListener(new AnimatorListenerAdapter(){@Override public void onAnimationEnd(Animator animator){transition.finished=true;if(!transition.cancelled)launch.run();}});
        transition.animation.start();return transition;
    }
    void cancel(){cancelled=true;if(animation!=null)animation.cancel();for(State state:states)state.restore();states.clear();}
}
