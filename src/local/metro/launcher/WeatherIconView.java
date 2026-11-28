package local.metro.launcher;

import android.content.Context;
import android.view.View;
import android.graphics.*;
import android.animation.ValueAnimator;

/** Small native weather pictogram; movement reflects the cached condition. */
final class WeatherIconView extends View {
    private final int code;private final boolean day,animated;private final Paint paint=new Paint(3);private float phase;private ValueAnimator animator;
    WeatherIconView(Context c,int condition,boolean isDay,boolean motion){super(c);code=condition;day=isDay;animated=motion;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    void start(){if(!animated || animator!=null)return;animator=ValueAnimator.ofFloat(0,1);animator.setDuration(16000);animator.setRepeatCount(ValueAnimator.INFINITE);animator.setInterpolator(new android.view.animation.LinearInterpolator());animator.addUpdateListener(a->{phase=(float)a.getAnimatedValue();invalidate();});animator.start();}
    void stop(){if(animator!=null){animator.cancel();animator=null;}}
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();start();}
    @Override protected void onDetachedFromWindow(){stop();super.onDetachedFromWindow();}
    @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);if(visibility==VISIBLE)start();else stop();}
    @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);float unit=Math.min(getWidth(),getHeight())/100f;canvas.save();canvas.translate((getWidth()-100*unit)/2,(getHeight()-100*unit)/2);canvas.scale(unit,unit);paint.setColor(Color.WHITE);paint.setStrokeCap(Paint.Cap.ROUND);
        if(code==0){if(day){paint.setStyle(Paint.Style.FILL);canvas.drawCircle(50,50,19,paint);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(5);canvas.save();canvas.rotate(phase*180,50,50);for(int i=0;i<8;i++){canvas.drawLine(50,15,50,23,paint);canvas.rotate(45,50,50);}canvas.restore();}else{paint.setStyle(Paint.Style.FILL);Path moon=new Path(),cut=new Path();moon.addCircle(49,50,29,Path.Direction.CW);cut.addCircle(63,38,26,Path.Direction.CW);moon.op(cut,Path.Op.DIFFERENCE);canvas.drawPath(moon,paint);}}
        else if(code==45 || code==48){paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(7);for(int i=0;i<3;i++){float shift=(float)Math.sin(phase*6.28+i)*4;canvas.drawLine(20+shift,30+i*19,80+shift,30+i*19,paint);}}
        else{float shift=(float)Math.sin(phase*6.28)*3;canvas.save();canvas.translate(shift,0);paint.setStyle(Paint.Style.FILL);canvas.drawCircle(31,48,17,paint);canvas.drawCircle(49,35,23,paint);canvas.drawCircle(70,48,18,paint);canvas.drawRect(29,40,72,65,paint);canvas.restore();
            if(code>=51){paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(4);float fall=(phase*8)%1;for(int i=0;i<3;i++){float x=32+i*18,y=73+fall*12;if(code>=71 && code<=77 || code==85 || code==86){canvas.drawLine(x-3,y,x+3,y,paint);canvas.drawLine(x,y-3,x,y+3,paint);}else canvas.drawLine(x+2,y-4,x-2,y+4,paint);}}
        }paint.setStyle(Paint.Style.FILL);canvas.restore();
    }
}
