package local.metro.launcher;

import android.app.*;
import android.animation.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.*;
import android.media.MediaMetadata;
import android.media.session.*;
import android.media.session.MediaController;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.io.*;

/** Native Android UI with explicit weather, wallpaper, and optional local DNS controls. */
public final class MainActivity extends Activity {
    private static final String[] DEFAULTS = {"org.smarttube.stable", "com.netflix.ninja", "com.plexapp.android", "com.amazon.amazonvideo.livingroom", "com.spotify.tv.android"};
    private static final int[] COLORS = {0xff254cdb, 0xffb51c35, 0xffa36100, 0xff1465ae, 0xff087d43};
    private final Handler handler = new Handler(Looper.getMainLooper());
    private android.content.SharedPreferences prefs;
    private TurnstileTransition launchTransition;
    private LinearLayout root;
    private TextView time, date, tileTime, tileDate;
    private FrameLayout mediaTile;
    private FrameLayout weatherTile;
    private String weatherSignature="";
    private WeatherIconView weatherIcon;
    private final ArrayList<AppTileBinding> appTileBindings=new ArrayList<>();
    private final ArrayList<LogoSweepView> logoSweeps=new ArrayList<>();
    private final Runnable mediaChanged=this::updateMedia;
    private static final class AppTileBinding{
        final App app;final FrameLayout tile,front,back;final int size;String signature="";boolean hasLive,playing;
        AppTileBinding(App a,FrameLayout t,FrameLayout f,FrameLayout b,int s){app=a;tile=t;front=f;back=b;size=s;}
    }
    private final Runnable liveAgain=()->{for(AppTileBinding b:appTileBindings)if(b.hasLive)showFace(b,true,true);};
    private final Runnable livePulse=new Runnable(){public void run(){for(AppTileBinding b:appTileBindings)if(b.hasLive && b.playing)showFace(b,false,true);handler.postDelayed(liveAgain,1400);handler.postDelayed(this,8500);}};
    private ImageView wallpaperImage;
    private AnimatorSet wallpaperAnimation;
    private Bitmap wallpaperBitmap;
    private String wallpaperKey="";
    private MediaSessionManager mediaManager;
    private final ArrayList<MediaController> controllers = new ArrayList<>();
    private boolean watchingMedia;
    private final MediaController.Callback mediaCallback = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata m) { updateMedia(); }
        @Override public void onPlaybackStateChanged(PlaybackState p) { updateMedia(); }
        @Override public void onSessionDestroyed() { updateMedia(); }
    };
    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsChanged = list -> attachMedia(list);
    private View initialFocus;
    private boolean appsPage;
    private boolean resumed;
    private String focusedPackage;
    private int accent;
    private boolean[][] occupied;
    private int packUnit,packGap,packLeft,packTop,packRows;
    private ArrayList<View> queuedTiles;
    private final LinkedHashMap<String,View> laidOutTiles=new LinkedHashMap<>();
    private ArrayList<String> homeOrder=new ArrayList<>();
    private String movingTile,moveOriginalOrder;
    private Map<String,Integer> moveOriginalPositions;
    private final Set<Integer> suppressedKeyUps=new HashSet<>();
    private final ArrayList<App> apps = new ArrayList<>();
    private final Runnable ticker = new Runnable() { public void run() { updateTime();updateWeather();WeatherClient.get(MainActivity.this).refresh(false,MainActivity.this::updateWeather);WallpaperClient.get(MainActivity.this).refresh(false,MainActivity.this::applyWallpaper);handler.postDelayed(this, 10000); } };
    private static final class App {
        final String pkg, label; final Drawable icon;
        App(String p, String l, Drawable i) { pkg=p; label=l; icon=i; }
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("tiles", MODE_PRIVATE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        if (state != null) appsPage=state.getBoolean("appsPage");
    }
    @Override protected void onResume() { super.onResume();NetworkFilterService.resumeIfEnabled(this);resumed=true; loadApps(); render(); watchMedia(); handler.removeCallbacks(ticker); handler.post(ticker);handler.removeCallbacks(livePulse);handler.postDelayed(livePulse,8500);if(getIntent().getBooleanExtra("show_network_filter",false)){getIntent().removeExtra("show_network_filter");handler.post(()->startActivity(new Intent(this,NetworkFilterActivity.class)));}if(getIntent().getBooleanExtra("show_appearance",false)){getIntent().removeExtra("show_appearance");handler.post(this::settingsMenu);} }
    @Override protected void onPause() { resumed=false;if(launchTransition!=null){if(launchTransition.isRunning())launchTransition.cancel();launchTransition=null;}for(LogoSweepView logo:logoSweeps)logo.setActive(false);handler.removeCallbacks(ticker);handler.removeCallbacks(livePulse);handler.removeCallbacks(liveAgain); stopMedia();if(wallpaperAnimation!=null)wallpaperAnimation.cancel();if(weatherIcon!=null)weatherIcon.stop(); super.onPause(); }
    @Override protected void onStop(){super.onStop();releaseHomeGraphics();}
    private void releaseHomeGraphics(){
        if(resumed)return;
        if(movingTile!=null){savePositions();movingTile=null;moveOriginalOrder=null;moveOriginalPositions=null;}
        if(wallpaperAnimation!=null){wallpaperAnimation.cancel();wallpaperAnimation=null;}
        if(weatherIcon!=null){weatherIcon.stop();weatherIcon=null;}
        for(LogoSweepView logo:logoSweeps)logo.setActive(false);
        if(wallpaperImage!=null)wallpaperImage.setImageDrawable(null);
        if(root!=null)root.removeAllViews();
        setContentView(new View(this));
        wallpaperImage=null;wallpaperBitmap=null;wallpaperKey="";root=null;
        appTileBindings.clear();logoSweeps.clear();laidOutTiles.clear();if(queuedTiles!=null)queuedTiles.clear();apps.clear();
        initialFocus=null;time=null;date=null;tileTime=null;tileDate=null;mediaTile=null;weatherTile=null;occupied=null;
    }
    @Override protected void onSaveInstanceState(Bundle state) { state.putBoolean("appsPage",appsPage); super.onSaveInstanceState(state); }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent);if(launchTransition!=null){launchTransition.cancel();launchTransition=null;}setIntent(intent);if(intent.getBooleanExtra("show_network_filter",false)){intent.removeExtra("show_network_filter");startActivity(new Intent(this,NetworkFilterActivity.class));return;}if(movingTile!=null){savePositions();movingTile=null;moveOriginalOrder=null;moveOriginalPositions=null;}if(intent.getBooleanExtra("show_appearance",false)){appsPage=false;render();handler.post(this::settingsMenu);return;} if(intent.hasCategory(Intent.CATEGORY_HOME) || intent.getBooleanExtra("reload_wallpaper",false)) { appsPage=false; focusedPackage=null; render(); } }
    private int dp(float n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private TextView text(String s, int size) {
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(Color.WHITE);
        t.setFontFeatureSettings("kern"); t.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL)); return t;
    }
    private void loadApps() {
        apps.clear(); LinkedHashMap<String,ResolveInfo> found=new LinkedHashMap<>();
        for(String category:new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER,Intent.CATEGORY_LAUNCHER}) {
            Intent query=new Intent(Intent.ACTION_MAIN).addCategory(category);
            for(ResolveInfo info:getPackageManager().queryIntentActivities(query,0)) {
                String p=info.activityInfo.packageName;
                if(!p.equals(getPackageName()) && !found.containsKey(p)) found.put(p,info);
            }
        }
        for(Map.Entry<String,ResolveInfo> entry:found.entrySet()) {
            try { apps.add(new App(entry.getKey(),entry.getValue().loadLabel(getPackageManager()).toString(),entry.getValue().loadIcon(getPackageManager()))); } catch(RuntimeException ignored) {}
        }
        Collections.sort(apps,(a,b)->a.label.compareToIgnoreCase(b.label));
    }
    private App find(String pkg) { for(App a:apps) if(a.pkg.equals(pkg)) return a; return null; }
    private String slot(int i) { return prefs.getString("slot"+i,DEFAULTS[i]); }
    private GradientDrawable solid(int color,int stroke) { GradientDrawable d=new GradientDrawable(); d.setColor(color); if(stroke!=0)d.setStroke(dp(3),stroke); return d; }
    private void focusable(View view,int color) {
        color=Color.argb(prefs.getInt("opacity",150),Color.red(color),Color.green(color),Color.blue(color));
        StateListDrawable bg=new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused},solid(color,Color.WHITE));
        bg.addState(new int[]{android.R.attr.state_pressed},solid(color,Color.WHITE));
        bg.addState(new int[]{},solid(color,0));
        view.setBackground(bg); view.setFocusable(true); view.setClickable(true);
        view.setOnFocusChangeListener((v,has)->{
            v.animate().scaleX(has?1.025f:1f).scaleY(has?1.025f:1f).setDuration(100).start();
            v.setElevation(has?dp(8):0);
            if(has && v.getTag() instanceof String)focusedPackage=(String)v.getTag();
        });
    }
    private TextView nav(String label,Runnable action) {
        TextView v=text(label,18); v.setGravity(Gravity.CENTER); v.setPadding(dp(18),dp(10),dp(18),dp(10));
        focusable(v,0xff161616); v.setOnClickListener(w->action.run()); return v;
    }
    private void render() { if(launchTransition!=null){launchTransition.cancel();launchTransition=null;}
        accent=prefs.getInt("accent",COLORS[0]); initialFocus=null;tileTime=null;tileDate=null;mediaTile=null;weatherTile=null;weatherSignature="";appTileBindings.clear();for(LogoSweepView logo:logoSweeps)logo.setActive(false);logoSweeps.clear();
        root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(46),dp(25),dp(46),dp(22)); root.setClipChildren(false);
        FrameLayout scene=new FrameLayout(this);scene.setBackgroundColor(0xff080808);wallpaperImage=new ImageView(this);wallpaperImage.setScaleType(ImageView.ScaleType.CENTER_CROP);scene.addView(wallpaperImage,new FrameLayout.LayoutParams(-1,-1));
        applyWallpaper();View dim=new View(this);dim.setBackgroundColor(0x88000000);scene.addView(dim,new FrameLayout.LayoutParams(-1,-1));scene.addView(root,new FrameLayout.LayoutParams(-1,-1));setContentView(scene);
        LinearLayout header=new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL); root.addView(header);
        LinearLayout titleBox=new LinearLayout(this); titleBox.setOrientation(LinearLayout.VERTICAL);
        time=text("",14); titleBox.addView(time);
        titleBox.addView(text(appsPage?"apps":"home",50)); header.addView(titleBox,new LinearLayout.LayoutParams(0,dp(106),1));
        date=text("",13);date.setTextColor(0xffb0b0b0);header.addView(date);updateTime();
        if(appsPage) renderApps(); else renderStart();
        TextView hint=text(movingTile!=null?"MOVE TILE    arrows  reposition    \u00b7    OK  save    \u00b7    BACK  cancel":appsPage?"OK  open    \u00b7    hold OK  tile options    \u00b7    BACK  home":"OK  open    \u00b7    hold OK  move / resize / hide    \u00b7    gear  customize",12);
        hint.setTextColor(0xffa8a8a8); hint.setPadding(0,dp(14),0,0); root.addView(hint);
        updateMedia();if(initialFocus!=null) initialFocus.requestFocus();
    }
    private void renderStart() {
        FrameLayout board=new FrameLayout(this); board.setClipChildren(false); board.setClipToPadding(false);
        ScrollView homeScroll=new ScrollView(this);homeScroll.setClipToPadding(false);homeScroll.setClipChildren(false);homeScroll.setPadding(dp(4),dp(4),dp(4),dp(4));homeScroll.addView(board,new ScrollView.LayoutParams(-1,-2));root.addView(homeScroll,new LinearLayout.LayoutParams(-1,0,1));
        int screenW=getResources().getDisplayMetrics().widthPixels;
        int screenH=getResources().getDisplayMetrics().heightPixels;
        int gap=dp(8), availableW=screenW-dp(92), availableH=screenH-dp(190);
        int u=Math.min((availableW-6*gap)/7,(availableH-2*gap)/3);
        int gridW=7*u+6*gap,gridH=3*u+2*gap;
        int left=(availableW-gridW)/2,top=Math.max(dp(10),(availableH-gridH)/2);
        occupied=new boolean[256][14];queuedTiles=new ArrayList<>();laidOutTiles.clear();packUnit=(u-gap)/2;packGap=gap;packLeft=(availableW-(14*packUnit+13*gap))/2-dp(4);packTop=dp(5);packRows=0;
        FrameLayout utilities=new FrameLayout(this);utilities.setClipChildren(false);
        utilities.setTag("@utilities");
        int mini=(u-gap)/2;
        FrameLayout[] shortcuts={miniTile("\u2637","all apps",()->{appsPage=true;focusedPackage=null;render();}),miniTile("\u2699","settings",this::settingsMenu),miniTile("\u25c8","accent color",this::appearance),miniTile("\u2193","Play Store",()->open("com.android.vending"))};
        for(int i=0;i<4;i++){FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(mini,mini);p.leftMargin=(i%2)*(mini+gap);p.topMargin=(i/2)*(mini+gap);utilities.addView(shortcuts[i],p);}
        place(board,utilities,0,0,1,1,u,gap,left,top);
        addTile(board,1,0,1,1,u,gap,left,top,0);
        addTile(board,2,0,1,1,u,gap,left,top,1);
        addTile(board,3,0,1,1,u,gap,left,top,2);
        addTile(board,4,0,1,1,u,gap,left,top,4);
        addTile(board,5,0,1,1,u,gap,left,top,3);
        FrameLayout clock=new FrameLayout(this);focusable(clock,accent);clock.setTag("@clock");clock.setOnLongClickListener(v->{widgetMenu("@clock","clock");return true;});clock.setContentDescription("date and time settings");clock.setOnClickListener(v->safeStart(new Intent(Settings.ACTION_DATE_SETTINGS)));
        LinearLayout clockContent=new LinearLayout(this);clockContent.setOrientation(LinearLayout.VERTICAL);clockContent.setGravity(Gravity.CENTER_VERTICAL);clockContent.setPadding(dp(9),0,dp(6),0);
        tileTime=text("",27);tileDate=text("",12);clockContent.addView(tileTime);clockContent.addView(tileDate);clock.addView(clockContent,new FrameLayout.LayoutParams(-1,-1));place(board,clock,6,0,1,1,u,gap,left,top);updateTime();
        mediaTile=new FrameLayout(this);focusable(mediaTile,0xff272727);mediaTile.setTag("@media");mediaTile.setOnLongClickListener(v->{widgetMenu("@media","now playing");return true;});mediaTile.setContentDescription("now playing");place(board,mediaTile,0,1,1,1,u,gap,left,top);
        weatherTile=new FrameLayout(this);focusable(weatherTile,accent);weatherTile.setTag("@weather");weatherTile.setOnLongClickListener(v->{widgetMenu("@weather","weather");return true;});weatherTile.setOnClickListener(v->weatherDetails());place(board,weatherTile,0,1,1,1,u,gap,left,top);updateWeather();
        android.os.StatFs disk=new android.os.StatFs(getFilesDir().getAbsolutePath());
        String free=String.format(Locale.getDefault(),"%.1f GB",disk.getAvailableBytes()/1073741824.0);
        FrameLayout storage=utilityTile(free,"free storage",()->safeStart(new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)));storage.setTag("@storage");storage.setOnLongClickListener(v->{widgetMenu("@storage","storage");return true;});place(board,storage,1,1,1,1,u,gap,left,top);
        int n=0;
        for(App app:apps){
            boolean pinned=false;for(int i=0;i<5;i++)if(app.pkg.equals(slot(i)))pinned=true;
            if(pinned)continue;
            try{if((getPackageManager().getApplicationInfo(app.pkg,0).flags & ApplicationInfo.FLAG_SYSTEM)!=0 && !prefs.getStringSet("pins",Collections.emptySet()).contains(app.pkg))continue;}catch(PackageManager.NameNotFoundException e){continue;}
            int cell=n+2;FrameLayout tile=appTile(app,accent,false);place(board,tile,cell%7,1+cell/7,1,1,u,gap,left,top);
            tile.setOnLongClickListener(v->{tileMenu(app.pkg,-1);return true;});n++;
        }
        finishLayout(board);
    }
    private void place(FrameLayout board,View v,int x,int y,int w,int h,int u,int gap,int left,int top) {
        queuedTiles.add(v);
    }
    private void finishLayout(FrameLayout board){
        LinkedHashMap<String,View> available=new LinkedHashMap<>();for(View v:queuedTiles){String id=String.valueOf(v.getTag());if(!isHidden(id) && !available.containsKey(id))available.put(id,v);}
        ArrayList<View> ordered=new ArrayList<>();for(String id:prefs.getString("order","").split("\\|")){View view=available.remove(id);if(view!=null)ordered.add(view);}ordered.addAll(available.values());
        homeOrder=new ArrayList<>();for(View v:ordered)homeOrder.add(String.valueOf(v.getTag()));
        HashSet<View> placed=new HashSet<>();
        if(movingTile!=null)for(View v:ordered)if(movingTile.equals(v.getTag()) && packTile(board,v,true))placed.add(v);
        for(View v:ordered)if(!placed.contains(v) && packTile(board,v,true))placed.add(v);
        for(View v:ordered)if(!placed.contains(v))packTile(board,v,false);
        for(View v:ordered){String id=String.valueOf(v.getTag());laidOutTiles.put(id,v);if(id.equals(focusedPackage) && v.isFocusable())initialFocus=v;}
        prefs.edit().putString("order",String.join("|",homeOrder)).apply();
        if(initialFocus!=null && initialFocus.getParent()==null)initialFocus=null;
        if(initialFocus==null)for(View v:ordered)if(v.isFocusable()){initialFocus=v;break;}
    }
    private boolean packTile(FrameLayout board,View v,boolean anchoredOnly) {
        String id=v.getTag() instanceof String?(String)v.getTag():"";if(isHidden(id))return false;
        int size=id.equals("@utilities")?2:prefs.getInt("size."+id,2);if(size<1 || size>4)size=2;
        int spanX=size==3?4:size,spanY=size==3?2:size;
        int px=prefs.getInt("pos.x."+id,-1),py=prefs.getInt("pos.y."+id,-1);boolean found=fits(px,py,spanX,spanY);
        if(!found && anchoredOnly)return false;
        for(int row=0;row<256-spanY && !found;row++)for(int col=0;col<=14-spanX;col++){
            boolean clear=true;for(int r=row;r<row+spanY;r++)for(int c=col;c<col+spanX;c++)if(occupied[r][c])clear=false;
            if(clear){px=col;py=row;found=true;break;}
        }
        if(!found)return false;for(int r=py;r<py+spanY;r++)for(int c=px;c<px+spanX;c++)occupied[r][c]=true;
        packRows=Math.max(packRows,py+spanY);FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(spanX*packUnit+(spanX-1)*packGap,spanY*packUnit+(spanY-1)*packGap);
        p.leftMargin=packLeft+px*(packUnit+packGap);p.topMargin=packTop+py*(packUnit+packGap);board.addView(v,p);board.setMinimumHeight(packTop+packRows*(packUnit+packGap));
        if(initialFocus==null && v.isFocusable())initialFocus=v;
        return true;
    }
    private boolean fits(int x,int y,int w,int h){if(x<0 || y<0 || x+w>14 || y+h>256)return false;for(int r=y;r<y+h;r++)for(int c=x;c<x+w;c++)if(occupied[r][c])return false;return true;}
    private void addTile(FrameLayout board,int x,int y,int w,int h,int u,int gap,int left,int top,int index) {
        App app=find(slot(index));
        FrameLayout tile=appTile(app,index==0?accent:COLORS[index],false);
        tile.setOnLongClickListener(v->{if(app==null)chooseApp(index);else tileMenu(app.pkg,index);return true;});
        if(app==null)tile.setOnClickListener(v->chooseApp(index));
        if(app!=null && !isHidden(app.pkg) && (initialFocus==null || app.pkg.equals(focusedPackage)))initialFocus=tile;
        place(board,tile,x,y,w,h,u,gap,left,top);
    }
    private FrameLayout appTile(App app,int color,boolean hero) {
        FrameLayout tile=new FrameLayout(this); focusable(tile,color);
        String label=app==null?"choose app":app.label;
        int tileSize=appsPage?2:prefs.getInt("size."+(app==null?"":app.pkg),2);
        tile.setContentDescription(label); tile.setTag(app==null?"":app.pkg);
        FrameLayout front=new FrameLayout(this);tile.addView(front,new FrameLayout.LayoutParams(-1,-1));
        if(app!=null) {
            LogoSweepView logo=new LogoSweepView(this,app.pkg,app.icon,!appsPage && prefs.getBoolean("logoMotion",true));logo.setActive(resumed);logoSweeps.add(logo);
            FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-1,-1);p.bottomMargin=dp(tileSize==1?4:tileSize==4?42:29);p.topMargin=dp(4);p.leftMargin=dp(4);p.rightMargin=dp(4);front.addView(logo,p);
        }
        TextView title=text(label,tileSize==4?23:14); title.setMaxLines(tileSize==4?2:1); title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        FrameLayout.LayoutParams tp=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);tp.leftMargin=dp(14);tp.rightMargin=dp(10);tp.bottomMargin=dp(hero?37:12);if(tileSize!=1)front.addView(title,tp);
        if(hero){TextView sub=text("your videos. your way.",12);sub.setTextColor(0xffe3f2f5);FrameLayout.LayoutParams sp=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);sp.leftMargin=dp(15);sp.bottomMargin=dp(15);front.addView(sub,sp);}
        if(app!=null){FrameLayout back=new FrameLayout(this);back.setAlpha(0);tile.addView(back,new FrameLayout.LayoutParams(-1,-1));appTileBindings.add(new AppTileBinding(app,tile,front,back,tileSize));}
        tile.setOnClickListener(v->{if(app==null)chooseApp(0);else open(app.pkg);});return tile;
    }
    private FrameLayout utilityTile(String glyph,String label,Runnable run) {
        FrameLayout tile=new FrameLayout(this);focusable(tile,0xff303030);tile.setContentDescription(label);
        TextView symbol=text(glyph,glyph.length()>4?23:40);symbol.setGravity(Gravity.CENTER);FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-1,-1);p.bottomMargin=dp(20);tile.addView(symbol,p);
        TextView caption=text(label,12);caption.setGravity(Gravity.CENTER);FrameLayout.LayoutParams c=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);c.bottomMargin=dp(12);tile.addView(caption,c);
        tile.setOnClickListener(v->run.run());return tile;
    }
    private FrameLayout miniTile(String glyph,String label,Runnable run){
        FrameLayout tile=new FrameLayout(this);focusable(tile,accent);tile.setContentDescription(label);
        TextView symbol=text(glyph,26);symbol.setGravity(Gravity.CENTER);tile.addView(symbol,new FrameLayout.LayoutParams(-1,-1));tile.setOnClickListener(v->run.run());return tile;
    }
    private void renderApps() {
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(false); scroll.setClipToPadding(false);scroll.setPadding(dp(4),dp(8),dp(4),dp(8));
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        GridLayout grid=new GridLayout(this); grid.setColumnCount(5);grid.setClipChildren(false);scroll.addView(grid);
        int width=(getResources().getDisplayMetrics().widthPixels-dp(100))/5;
        for(int i=0;i<apps.size();i++){
            App app=apps.get(i);FrameLayout tile=appTile(app,0xff242424,false);
            GridLayout.LayoutParams p=new GridLayout.LayoutParams(GridLayout.spec(i/5),GridLayout.spec(i%5));p.width=width-dp(8);p.height=p.width;p.setMargins(dp(4),dp(4),dp(4),dp(4));grid.addView(tile,p);
            tile.setOnLongClickListener(v->{new AlertDialog.Builder(this).setTitle(app.label).setItems(new String[]{"show on home","resize home tile","hide from home","app info"},(d,n)->{if(n==0)pin(app.pkg);if(n==1)resize(app.pkg,true);if(n==2)hide(app.pkg);if(n==3)appInfo(app.pkg);}).show();return true;});
            if(initialFocus==null || app.pkg.equals(focusedPackage))initialFocus=tile;
        }
    }
    private void chooseApp(int index) {
        String[] names=new String[apps.size()];for(int i=0;i<apps.size();i++)names[i]=apps.get(i).label;
        new AlertDialog.Builder(this).setTitle("choose a tile").setItems(names,(d,n)->{prefs.edit().putString("slot"+index,apps.get(n).pkg).apply();focusedPackage=apps.get(n).pkg;render();}).setNegativeButton("cancel",null).show();
    }
    private boolean isHidden(String id){return prefs.getStringSet("hidden",Collections.emptySet()).contains(id);}
    private void hide(String id){Set<String> hidden=new HashSet<>(prefs.getStringSet("hidden",Collections.emptySet()));hidden.add(id);prefs.edit().putStringSet("hidden",hidden).apply();focusedPackage=null;render();Toast.makeText(this,"Hidden from home",Toast.LENGTH_SHORT).show();}
    private void pin(String pkg){Set<String> hidden=new HashSet<>(prefs.getStringSet("hidden",Collections.emptySet()));hidden.remove(pkg);Set<String> pins=new HashSet<>(prefs.getStringSet("pins",Collections.emptySet()));pins.add(pkg);prefs.edit().putStringSet("hidden",hidden).putStringSet("pins",pins).apply();appsPage=false;focusedPackage=pkg;render();}
    private void appInfo(String pkg){safeStart(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+pkg)));}
    private void resize(String id,boolean compact){
        String[] labels=compact?new String[]{"small square (icon only)","medium square","double wide","large square"}:new String[]{"medium square","double wide","large square"};
        new AlertDialog.Builder(this).setTitle("tile size").setItems(labels,(d,n)->{int size=compact?new int[]{1,2,3,4}[n]:new int[]{2,3,4}[n];prefs.edit().putInt("size."+id,size).apply();render();}).show();
    }
    private void tileMenu(String pkg,int index){
        App app=find(pkg);new AlertDialog.Builder(this).setTitle(app==null?"tile options":app.label).setItems(new String[]{"move tile","resize tile","hide from home","change app","app info"},(d,n)->{
            if(n==0)beginMove(pkg);if(n==1)resize(pkg,true);if(n==2)hide(pkg);if(n==4)appInfo(pkg);
            if(n==3){if(index>=0)chooseApp(index);else{String[] labels=new String[apps.size()];for(int i=0;i<apps.size();i++)labels[i]=apps.get(i).label;new AlertDialog.Builder(this).setTitle("choose app").setItems(labels,(dialog,which)->{Set<String> hidden=new HashSet<>(prefs.getStringSet("hidden",Collections.emptySet()));hidden.add(pkg);prefs.edit().putStringSet("hidden",hidden).apply();pin(apps.get(which).pkg);}).show();}}
        }).show();
    }
    private void widgetMenu(String id,String label){new AlertDialog.Builder(this).setTitle(label).setItems(new String[]{"move tile","resize tile","hide from home"},(d,n)->{if(n==0)beginMove(id);else if(n==1)resize(id,false);else hide(id);}).show();}
    private void beginMove(String id){
        moveOriginalOrder=String.join("|",homeOrder);moveOriginalPositions=new HashMap<>();for(Map.Entry<String,?> entry:prefs.getAll().entrySet())if(entry.getKey().startsWith("pos.") && entry.getValue() instanceof Integer)moveOriginalPositions.put(entry.getKey(),(Integer)entry.getValue());
        savePositions();movingTile=id;focusedPackage=id;render();
    }
    private void savePositions(){android.content.SharedPreferences.Editor edit=prefs.edit();for(Map.Entry<String,View> entry:laidOutTiles.entrySet()){if(!(entry.getValue().getLayoutParams() instanceof FrameLayout.LayoutParams))continue;FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)entry.getValue().getLayoutParams();edit.putInt("pos.x."+entry.getKey(),(p.leftMargin-packLeft)/(packUnit+packGap));edit.putInt("pos.y."+entry.getKey(),(p.topMargin-packTop)/(packUnit+packGap));}edit.apply();}
    private void endMove(boolean save){String id=movingTile;if(save)savePositions();else{android.content.SharedPreferences.Editor edit=prefs.edit().putString("order",moveOriginalOrder);for(String key:prefs.getAll().keySet())if(key.startsWith("pos."))edit.remove(key);if(moveOriginalPositions!=null)for(Map.Entry<String,Integer> entry:moveOriginalPositions.entrySet())edit.putInt(entry.getKey(),entry.getValue());edit.apply();}movingTile=null;moveOriginalOrder=null;moveOriginalPositions=null;focusedPackage=id;render();}
    private void moveTile(int key){
        View source=laidOutTiles.get(movingTile);if(source==null)return;FrameLayout.LayoutParams from=(FrameLayout.LayoutParams)source.getLayoutParams();int x=(from.leftMargin-packLeft)/(packUnit+packGap),y=(from.topMargin-packTop)/(packUnit+packGap),spanX=(from.width+packGap)/(packUnit+packGap),spanY=(from.height+packGap)/(packUnit+packGap);
        x+=key==KeyEvent.KEYCODE_DPAD_LEFT?-1:key==KeyEvent.KEYCODE_DPAD_RIGHT?1:0;y+=key==KeyEvent.KEYCODE_DPAD_UP?-1:key==KeyEvent.KEYCODE_DPAD_DOWN?1:0;if(x<0 || y<0 || x+spanX>14 || y+spanY>256)return;
        prefs.edit().putInt("pos.x."+movingTile,x).putInt("pos.y."+movingTile,y).apply();focusedPackage=movingTile;render();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        int key=event.getKeyCode();if(event.getAction()==KeyEvent.ACTION_UP && suppressedKeyUps.remove(key))return true;
        if(movingTile!=null){if(event.getAction()==KeyEvent.ACTION_DOWN){suppressedKeyUps.add(key);if(key==KeyEvent.KEYCODE_BACK)endMove(false);else if(key==KeyEvent.KEYCODE_DPAD_CENTER || key==KeyEvent.KEYCODE_ENTER)endMove(true);else if(key==KeyEvent.KEYCODE_DPAD_LEFT || key==KeyEvent.KEYCODE_DPAD_RIGHT || key==KeyEvent.KEYCODE_DPAD_UP || key==KeyEvent.KEYCODE_DPAD_DOWN)moveTile(key);}return true;}
        return super.dispatchKeyEvent(event);
    }
    private void hiddenTiles(){
        ArrayList<String> ids=new ArrayList<>(prefs.getStringSet("hidden",Collections.emptySet()));Collections.sort(ids);
        if(ids.isEmpty()){Toast.makeText(this,"No hidden tiles",Toast.LENGTH_SHORT).show();return;}
        String[] labels=new String[ids.size()];for(int i=0;i<ids.size();i++){App app=find(ids.get(i));labels[i]=app==null?ids.get(i).replace("@",""):app.label;}
        new AlertDialog.Builder(this).setTitle("restore a hidden tile").setItems(labels,(d,n)->{String id=ids.get(n);Set<String> hidden=new HashSet<>(prefs.getStringSet("hidden",Collections.emptySet()));hidden.remove(id);prefs.edit().putStringSet("hidden",hidden).apply();if(!id.startsWith("@"))pin(id);else render();}).show();
    }
    private void appearance() {
        String[] names={"cobalt","teal","violet","orange","green","magenta"};
        int[] colors={0xff254cdb,0xff007f99,0xff6940a5,0xffb85108,0xff087d43,0xffa32272};
        new AlertDialog.Builder(this).setTitle("accent color").setItems(names,(d,n)->{prefs.edit().putInt("accent",colors[n]).apply();render();}).show();
    }
    private void settingsMenu() {
        new AlertDialog.Builder(this).setTitle("customize").setItems(new String[]{"TV settings","accent color","remote buttons","now playing access","tile appearance","wallpaper","weather","network filtering","about / privacy"},(d,n)->{
            if(n==0)safeStart(new Intent(Settings.ACTION_SETTINGS));
            if(n==1)appearance();
            if(n==2)remoteButtonsMenu();
            if(n==3)safeStart(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            if(n==4)transparency();
            if(n==5)wallpaperOptions();
            if(n==6)weatherOptions();
            if(n==7)startActivity(new Intent(this,NetworkFilterActivity.class));
            if(n==8)new AlertDialog.Builder(this).setTitle("Metro Home 1.7").setMessage("Free Android TV launcher preview.\n\nInternet access is used for optional Open-Meteo weather for your selected location and optional Microsoft Bing or Wikimedia Commons photos. These providers receive your public IP; the weather request includes your selected weather coordinates. No device location permission, accounts, analytics SDKs, ads, or telemetry. Each online feature has an off switch.\n\nTile choices and button assignments stay on this device. The remote service handles the YouTube, Netflix, Disney+, Paramount+ and TV/Guide buttons. It cannot read screen content and does not monitor other apps opening. Now playing uses notification access for media-session metadata and locally supplied artwork. Notification text is not read. Recent playback details stay only in memory and are cleared when the process or listener stops.\n\nOptional network filtering uses a local Android VPN interface for certain video streaming services and launcher DNS only. It forwards allowed queries to the existing network DNS servers, saves no DNS traffic logs, and can be stopped from Customize or its Android notification. It does not decrypt video or route it through a remote server.\n\nSystem firmware and other apps retain their own network access.").setPositiveButton("OK",null).show();
        }).show();
    }
    private boolean remoteAccessEnabled(){
        android.view.accessibility.AccessibilityManager manager=(android.view.accessibility.AccessibilityManager)getSystemService(ACCESSIBILITY_SERVICE);
        for(android.accessibilityservice.AccessibilityServiceInfo info:manager.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)){
            android.content.pm.ServiceInfo service=info.getResolveInfo().serviceInfo;
            if(service!=null && getPackageName().equals(service.packageName) && SmartTubeService.class.getName().equals(service.name))return true;
        }return false;
    }
    private void remoteButtonsMenu(){
        String[] rows=new String[6];rows[0]="remote button access: "+(remoteAccessEnabled()?"on":"off \u2014 enable");
        for(int i=0;i<4;i++)rows[i+1]=RemoteButtons.NAMES[i]+" \u2192 "+RemoteButtons.description(this,i);rows[5]="restore button defaults";
        new AlertDialog.Builder(this).setTitle("remote buttons").setItems(rows,(d,n)->{
            if(n==0)new AlertDialog.Builder(this).setTitle("remote button access").setMessage("Metro Home uses Android accessibility access to receive the branded remote buttons while other apps are open. It handles only these button presses, cannot read screen content, and does not save key history.\n\nEnable Metro remote buttons in Android's Accessibility settings.").setPositiveButton("open settings",(dialog,which)->safeStart(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))).setNegativeButton("cancel",(dialog,which)->remoteButtonsMenu()).show();
            else if(n<5)chooseRemoteApp(n-1);
            else new AlertDialog.Builder(this).setTitle("restore button defaults?").setMessage("YouTube will open SmartTube when installed. Netflix, Disney+ and Paramount+ will use their original actions. Your tile layout stays as it is.").setPositiveButton("restore",(dialog,which)->{RemoteButtons.reset(this);remoteButtonsMenu();}).setNegativeButton("cancel",(dialog,which)->remoteButtonsMenu()).show();
        }).setNegativeButton("close",null).show();
    }
    private void chooseRemoteApp(int button){
        String[] choices=new String[apps.size()+2];choices[0]="original button action";choices[1]="do nothing";
        String target=RemoteButtons.target(this,button);int selected=RemoteButtons.ORIGINAL.equals(target)?0:RemoteButtons.NONE.equals(target)?1:-1;
        for(int i=0;i<apps.size();i++){choices[i+2]=apps.get(i).label;if(apps.get(i).pkg.equals(target))selected=i+2;}
        new AlertDialog.Builder(this).setTitle(RemoteButtons.NAMES[button]+" button").setSingleChoiceItems(choices,selected,(dialog,which)->{
            String assignment=which==0?RemoteButtons.ORIGINAL:which==1?RemoteButtons.NONE:apps.get(which-2).pkg;
            RemoteButtons.assign(this,button,assignment);dialog.dismiss();remoteButtonsMenu();
        }).setNegativeButton("back",(dialog,which)->remoteButtonsMenu()).show();
    }
    private void safeStart(Intent i) { try{startActivity(i);}catch(RuntimeException e){Toast.makeText(this,"This setting is unavailable on this TV",Toast.LENGTH_SHORT).show();} }
    private void transparency(){
        new AlertDialog.Builder(this).setTitle("tile appearance").setItems(new String[]{"solid","25% transparent","40% transparent","60% transparent","80% transparent","clear","app opening animation"},(d,n)->{if(n==6){launchAnimationOptions();return;}int[] opacity={255,192,150,102,51,0};prefs.edit().putInt("opacity",opacity[n]).apply();render();}).setNeutralButton("logo motion",(d,n)->new AlertDialog.Builder(this).setTitle("logo motion").setSingleChoiceItems(new String[]{"slow sweeping cascade","still logos"},prefs.getBoolean("logoMotion",true)?0:1,(dialog,choice)->{prefs.edit().putBoolean("logoMotion",choice==0).apply();dialog.dismiss();render();}).setNegativeButton("back",null).show()).show();
    }
    private void wallpaperOptions(){
        new AlertDialog.Builder(this).setTitle("wallpaper").setItems(new String[]{"Teal horizon (offline)","Violet dusk (offline)","Amber ridges (offline)","Microsoft Bing daily photo","Wikimedia Commons daily rotation","choose local photo","toggle gentle motion","black background","photo credits","toggle automatic downloads"},(d,n)->{
            if(n<5){final int source=n;Runnable choose=()->{prefs.edit().putInt("photo",source).putBoolean("wallpaper",true).remove("photoUri").putBoolean("onlineWallpaperEnabled",source>=3).apply();render();if(source>=3)WallpaperClient.get(this).refresh(true,this::applyWallpaper);};
                if(source>=3)new AlertDialog.Builder(this).setTitle("Enable online wallpaper?").setMessage("A daily photo will download directly from "+(source==3?"Microsoft Bing":"Wikimedia Commons")+". The provider receives your public IP. Images and credits are cached on this device. Automatic downloads can be turned off here. Photo rights and credits remain with their original creators.").setPositiveButton("Enable",(dialog,which)->choose.run()).setNegativeButton("Cancel",null).show();else choose.run();}
            if(n==5){Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);try{startActivityForResult(pick,42);}catch(RuntimeException e){Toast.makeText(this,"No photo picker is installed.",Toast.LENGTH_LONG).show();}}
            if(n==6){prefs.edit().putBoolean("motion",!prefs.getBoolean("motion",true)).apply();render();}
            if(n==7){prefs.edit().putBoolean("wallpaper",false).apply();render();}
            if(n==8){String msg=getString(getResources().getIdentifier("wallpaper_credit","string",getPackageName()));File local=new File(getExternalFilesDir("wallpapers"),"daily-credit.txt");if(local.isFile())try{msg+="\n\nLatest online photo:\n"+new String(java.nio.file.Files.readAllBytes(local.toPath()),java.nio.charset.StandardCharsets.UTF_8);}catch(IOException ignored){}new AlertDialog.Builder(this).setTitle("photo credits").setMessage(msg).setPositiveButton("Close",null).show();}
            if(n==9){boolean enabled=!prefs.getBoolean("onlineWallpaperEnabled",false);prefs.edit().putBoolean("onlineWallpaperEnabled",enabled).apply();Toast.makeText(this,enabled?"Online wallpaper downloads on":"Online wallpaper downloads off",Toast.LENGTH_SHORT).show();}
        }).show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(request!=42 || result!=RESULT_OK || data==null || data.getData()==null)return;
        try{getContentResolver().takePersistableUriPermission(data.getData(),data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION);prefs.edit().putString("photoUri",data.getData().toString()).putBoolean("wallpaper",true).apply();render();}catch(RuntimeException e){Toast.makeText(this,"Could not keep access to this photo",Toast.LENGTH_SHORT).show();}
    }
    private void applyWallpaper(){
        if(!resumed || wallpaperImage==null)return;
        if(wallpaperAnimation!=null)wallpaperAnimation.cancel();
        if(!prefs.getBoolean("wallpaper",true)){wallpaperImage.setImageDrawable(null);return;}
        String uri=prefs.getString("photoUri",null);int index=prefs.getInt("photo",0);
        File daily=new File(getExternalFilesDir("wallpapers"),"daily.jpg");
        String key=uri!=null?uri:(index==3 || index==4) && daily.isFile()?daily.getAbsolutePath()+daily.lastModified():"bundled"+(index%3);
        if(!key.equals(wallpaperKey) || wallpaperBitmap==null){
            Bitmap decoded=null;BitmapFactory.Options opts=new BitmapFactory.Options();opts.inScaled=false;
            try{
                if(uri!=null){android.net.Uri source=android.net.Uri.parse(uri);opts.inJustDecodeBounds=true;try(InputStream stream=getContentResolver().openInputStream(source)){BitmapFactory.decodeStream(stream,null,opts);}opts.inSampleSize=1;while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>1920)opts.inSampleSize*=2;opts.inJustDecodeBounds=false;try(InputStream stream=getContentResolver().openInputStream(source)){decoded=BitmapFactory.decodeStream(stream,null,opts);}}
                else if((index==3 || index==4) && daily.isFile()){opts.inJustDecodeBounds=true;BitmapFactory.decodeFile(daily.getAbsolutePath(),opts);opts.inSampleSize=1;while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>1920)opts.inSampleSize*=2;opts.inJustDecodeBounds=false;decoded=BitmapFactory.decodeFile(daily.getAbsolutePath(),opts);}
            }catch(IOException|RuntimeException ignored){}
            if(decoded==null){String[] names={"wallpaper","wallpaper_forest","wallpaper_arches"};int resource=getResources().getIdentifier(names[index%3],"drawable",getPackageName());opts.inJustDecodeBounds=false;opts.inSampleSize=1;decoded=BitmapFactory.decodeResource(getResources(),resource,opts);}
            wallpaperBitmap=decoded;wallpaperKey=key;
        }
        wallpaperImage.setImageBitmap(wallpaperBitmap);wallpaperImage.setScaleX(1.04f);wallpaperImage.setScaleY(1.04f);wallpaperImage.setTranslationX(0);
        if(resumed && prefs.getBoolean("motion",true)){
            ObjectAnimator zoomX=ObjectAnimator.ofFloat(wallpaperImage,View.SCALE_X,1.04f,1.12f),zoomY=ObjectAnimator.ofFloat(wallpaperImage,View.SCALE_Y,1.04f,1.12f),pan=ObjectAnimator.ofFloat(wallpaperImage,View.TRANSLATION_X,-dp(10),dp(10));
            for(ObjectAnimator animator:new ObjectAnimator[]{zoomX,zoomY,pan}){animator.setDuration(45000);animator.setRepeatMode(ValueAnimator.REVERSE);animator.setRepeatCount(ValueAnimator.INFINITE);animator.setInterpolator(new android.view.animation.LinearInterpolator());}
            wallpaperAnimation=new AnimatorSet();wallpaperAnimation.playTogether(zoomX,zoomY,pan);wallpaperAnimation.start();
        }
    }
    private void launchAnimationOptions(){new AlertDialog.Builder(this).setTitle("App opening animation").setSingleChoiceItems(new String[]{"turnstile cascade","instant"},prefs.getBoolean("turnstileLaunch",true)?0:1,(dialog,choice)->{prefs.edit().putBoolean("turnstileLaunch",choice==0).apply();dialog.dismiss();}).setNegativeButton("Back",null).show();}
    private void open(String pkg) {
        if(launchTransition!=null && launchTransition.isRunning())return;
        Intent intent=getPackageManager().getLeanbackLaunchIntentForPackage(pkg);if(intent==null)intent=getPackageManager().getLaunchIntentForPackage(pkg);
        if(intent==null){Toast.makeText(this,"App unavailable. Hold OK to change this tile.",Toast.LENGTH_LONG).show();return;}
        intent.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);final Intent target=intent;
        if(!resumed || !prefs.getBoolean("turnstileLaunch",true) || !ValueAnimator.areAnimatorsEnabled()){safeStart(target);return;}
        View selected=laidOutTiles.get(pkg);if(selected==null)selected=getCurrentFocus();
        ArrayList<View> visible=new ArrayList<>(laidOutTiles.values());
        if(appsPage && selected!=null && selected.getParent() instanceof GridLayout){GridLayout grid=(GridLayout)selected.getParent();for(int i=0;i<grid.getChildCount();i++)visible.add(grid.getChildAt(i));}
        launchTransition=TurnstileTransition.start(visible,selected,()->{
            if(!resumed)return;
            try{startActivity(target);overridePendingTransition(android.R.anim.fade_in,0);}
            catch(RuntimeException e){if(launchTransition!=null){launchTransition.cancel();launchTransition=null;}Toast.makeText(this,"Could not open this app",Toast.LENGTH_SHORT).show();}
        });
        if(launchTransition==null)safeStart(target);
    }
    private void updateTime() {
        if(time==null)return;Date now=new Date();String stamp=new SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(this)?"HH:mm":"h:mm",Locale.getDefault()).format(now);
        time.setText(stamp);if(date!=null)date.setText(new SimpleDateFormat("EEEE, MMMM d",Locale.getDefault()).format(now));
        if(tileTime!=null)tileTime.setText(stamp);if(tileDate!=null)tileDate.setText(new SimpleDateFormat("EEE, MMM d",Locale.getDefault()).format(now));
    }
    private String temperature(double fahrenheit){double value=prefs.getBoolean("celsius",false)?(fahrenheit-32)*5/9:fahrenheit;return Math.round(value)+"\u00b0";}
    private void updateWeather(){
        if(weatherTile==null)return;WeatherClient client=WeatherClient.get(this);WeatherClient.Weather w=client.weather;int size=prefs.getInt("size.@weather",2);boolean enabled=prefs.getBoolean("weatherEnabled",false),big=size==4,wide=size==3;
        boolean stale=w!=null && System.currentTimeMillis()-w.fetched>90*60*1000L;String signature=(w==null?"empty":w.fetched)+":"+prefs.getBoolean("celsius",false)+":"+size+":"+enabled+":"+client.error+":"+stale;
        if(signature.equals(weatherSignature))return;weatherSignature=signature;weatherTile.removeAllViews();if(weatherIcon!=null)weatherIcon.stop();
        TextView city=text(WeatherClient.get(this).label(),11);city.setPadding(dp(8),dp(7),0,0);weatherTile.addView(city,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
        if(w==null){TextView waiting=text(enabled?(client.error==null?"updating weather":"weather unavailable"):"weather updates off",15);waiting.setGravity(Gravity.CENTER);weatherTile.addView(waiting,new FrameLayout.LayoutParams(-1,-1));return;}
        LinearLayout body=new LinearLayout(this);body.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);body.setGravity(Gravity.CENTER);body.setPadding(dp(7),0,dp(7),0);FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(-1,-1);bp.topMargin=dp(23);bp.bottomMargin=dp(5);weatherTile.addView(body,bp);
        LinearLayout now=new LinearLayout(this);now.setOrientation(LinearLayout.VERTICAL);now.setGravity(Gravity.CENTER);LinearLayout line=new LinearLayout(this);line.setGravity(Gravity.CENTER);weatherIcon=new WeatherIconView(this,w.code,w.isDay,true);line.addView(weatherIcon,new LinearLayout.LayoutParams(dp(big?64:wide?36:28),dp(big?64:wide?36:28)));TextView degrees=text(temperature(w.temperature),big?44:wide?30:26);line.addView(degrees);now.addView(line);
        TextView condition=text(!enabled?"updates off":stale?"cached \u00b7 "+WeatherClient.condition(w.code):WeatherClient.condition(w.code),big?14:10);condition.setSingleLine(true);condition.setEllipsize(android.text.TextUtils.TruncateAt.END);condition.setGravity(Gravity.CENTER);now.addView(condition,new LinearLayout.LayoutParams(-1,-2));
        body.addView(now,wide?new LinearLayout.LayoutParams(0,-1,.9f):new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout forecast=new LinearLayout(this);forecast.setGravity(Gravity.CENTER);
        for(WeatherClient.Day day:w.forecast){LinearLayout column=new LinearLayout(this);column.setOrientation(LinearLayout.VERTICAL);column.setGravity(Gravity.CENTER);String name=java.time.LocalDate.parse(day.date).getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT,Locale.getDefault());TextView heading=text(name,big?12:wide?10:8);column.addView(heading);WeatherIconView symbol=new WeatherIconView(this,day.code,true,false);column.addView(symbol,new LinearLayout.LayoutParams(dp(big?30:wide?23:14),dp(big?30:wide?23:14)));TextView range=text(temperature(day.high)+" "+temperature(day.low),big?12:wide?10:8);column.addView(range);column.setContentDescription(name+", "+WeatherClient.condition(day.code)+", high "+temperature(day.high)+", low "+temperature(day.low));forecast.addView(column,new LinearLayout.LayoutParams(0,-2,1));}
        if(w.forecast.length==0){TextView pending=text("forecast updating",10);forecast.addView(pending);}
        body.addView(forecast,wide?new LinearLayout.LayoutParams(0,-1,1.3f):new LinearLayout.LayoutParams(-1,dp(big?70:36)));
        weatherTile.setContentDescription("Weather for "+WeatherClient.get(this).label()+", "+temperature(w.temperature)+", "+WeatherClient.condition(w.code)+", three day forecast");if(!resumed)weatherIcon.stop();
    }
    private void weatherDetails(){WeatherClient.Weather w=WeatherClient.get(this).weather;String details=w==null?"Weather has not loaded yet.":WeatherClient.condition(w.code)+"\nFeels like "+temperature(w.feels)+"\nHigh "+temperature(w.high)+" / Low "+temperature(w.low)+"\n\nUpdated "+new SimpleDateFormat("MMM d, h:mm a",Locale.getDefault()).format(new Date(w.fetched));new AlertDialog.Builder(this).setTitle(WeatherClient.get(this).label()).setMessage(details+"\n\nWeather data: Open-Meteo. Cached data is retained when updates fail.").setPositiveButton("refresh",(d,n)->WeatherClient.get(this).refresh(true,this::updateWeather)).setNeutralButton("settings",(d,n)->weatherOptions()).setNegativeButton("close",null).show();}
    private void weatherOptions(){new AlertDialog.Builder(this).setTitle("weather").setItems(new String[]{"choose location","refresh now","toggle automatic updates","switch \u00b0F / \u00b0C"},(d,n)->{
        if(n==0)chooseWeatherLocation();
        if(n==1){if(!WeatherClient.get(this).hasLocation())chooseWeatherLocation();else WeatherClient.get(this).refresh(true,this::updateWeather);}
        if(n==2){if(!WeatherClient.get(this).hasLocation()){chooseWeatherLocation();return;}boolean enabled=!prefs.getBoolean("weatherEnabled",false);prefs.edit().putBoolean("weatherEnabled",enabled).apply();Toast.makeText(this,enabled?"Weather updates on":"Weather updates off",Toast.LENGTH_SHORT).show();}
        if(n==3)prefs.edit().putBoolean("celsius",!prefs.getBoolean("celsius",false)).apply();updateWeather();}).show();}
    private void chooseWeatherLocation(){
        EditText input=new EditText(this);input.setSingleLine(true);input.setHint("City or postal code");
        new AlertDialog.Builder(this).setTitle("Weather location").setMessage("Optional: your search goes to Open-Meteo. Selecting a result enables weather requests using that location's coordinates. The provider receives your public IP. No device location permission is used.")
            .setView(input).setPositiveButton("Search",(dialog,which)->{
                Toast.makeText(this,"Searching locations...",Toast.LENGTH_SHORT).show();
                WeatherClient.get(this).search(input.getText().toString(),(locations,error)->{
                    if(isFinishing() || isDestroyed())return;
                    if(error!=null){new AlertDialog.Builder(this).setTitle("Weather location").setMessage(error).setPositiveButton("Close",null).show();return;}
                    String[] names=new String[locations.size()];for(int i=0;i<names.length;i++)names[i]=locations.get(i).label;
                    new AlertDialog.Builder(this).setTitle("Choose location").setItems(names,(d,n)->{WeatherClient.get(this).select(locations.get(n));weatherSignature="";updateWeather();WeatherClient.get(this).refresh(true,this::updateWeather);}).setNegativeButton("Cancel",null).show();
                });
            }).setNegativeButton("Cancel",null).show();
    }
    private void watchMedia() {
        stopMedia();NowPlayingService.observe(mediaChanged);mediaManager=(MediaSessionManager)getSystemService(MEDIA_SESSION_SERVICE);
        try{ComponentName listener=new ComponentName(this,NowPlayingService.class);mediaManager.addOnActiveSessionsChangedListener(sessionsChanged,listener,handler);watchingMedia=true;attachMedia(mediaManager.getActiveSessions(listener));}
        catch(SecurityException e){watchingMedia=false;updateMedia();}
    }
    private void stopMedia(){
        NowPlayingService.unobserve(mediaChanged);
        if(mediaManager!=null && watchingMedia)mediaManager.removeOnActiveSessionsChangedListener(sessionsChanged);watchingMedia=false;
        for(MediaController c:controllers)c.unregisterCallback(mediaCallback);controllers.clear();
    }
    private void attachMedia(java.util.List<MediaController> list){
        for(MediaController c:controllers)c.unregisterCallback(mediaCallback);controllers.clear();
        if(list!=null)for(MediaController c:list){controllers.add(c);c.registerCallback(mediaCallback,handler);}updateMedia();
    }
    private void updateMedia(){
        updateAppLiveTiles();
        if(mediaTile==null)return;mediaTile.removeAllViews();MediaController chosen=null;
        for(MediaController c:controllers){PlaybackState s=c.getPlaybackState();if(s==null)continue;if(s.getState()==PlaybackState.STATE_PLAYING){chosen=c;break;}if(chosen==null && (s.getState()==PlaybackState.STATE_PAUSED || s.getState()==PlaybackState.STATE_BUFFERING || s.getState()==PlaybackState.STATE_CONNECTING))chosen=c;}
        final MediaController active=chosen;
        MediaMetadata meta=active==null?null:active.getMetadata();
        if(meta!=null){Bitmap art=meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);if(art==null)art=meta.getBitmap(MediaMetadata.METADATA_KEY_ART);if(art==null)art=meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            if(art!=null){ImageView cover=new ImageView(this);cover.setImageBitmap(art);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);mediaTile.addView(cover,new FrameLayout.LayoutParams(-1,-1));View shade=new View(this);shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0x55000000,0xcc000000}));mediaTile.addView(shade,new FrameLayout.LayoutParams(-1,-1));}}
        TextView heading=text(active!=null && active.getPlaybackState()!=null && active.getPlaybackState().getState()!=PlaybackState.STATE_PLAYING?"paused":"now playing",10);heading.setPadding(dp(8),dp(7),0,0);mediaTile.addView(heading,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
        String title=meta==null?null:meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);if((title==null || title.isEmpty()) && meta!=null)title=meta.getString(MediaMetadata.METADATA_KEY_TITLE);
        String artist=meta==null?null:meta.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if(title==null || title.isEmpty()){App app=active==null?null:find(active.getPackageName());title=active!=null?(app==null?"media session":app.label):watchingMedia?"nothing playing":"enable media access";}
        if(artist==null || artist.isEmpty()){App app=active==null?null:find(active.getPackageName());artist=app==null?"local media controls":app.label;}
        LinearLayout caption=new LinearLayout(this);caption.setOrientation(LinearLayout.VERTICAL);caption.setPadding(dp(8),0,dp(8),dp(8));TextView song=text(title,14);song.setMaxLines(2);song.setEllipsize(android.text.TextUtils.TruncateAt.END);caption.addView(song);TextView performer=text(artist,10);performer.setSingleLine(true);performer.setEllipsize(android.text.TextUtils.TruncateAt.END);caption.addView(performer);mediaTile.addView(caption,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        mediaTile.setContentDescription("now playing: "+title+", "+artist);
        mediaTile.setOnClickListener(v->{if(active!=null)open(active.getPackageName());else if(!watchingMedia)safeStart(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));else Toast.makeText(this,"Start playback in a media app",Toast.LENGTH_SHORT).show();});
    }
    private static String mediaTitle(MediaMetadata metadata){if(metadata==null)return null;for(String key:new String[]{MediaMetadata.METADATA_KEY_DISPLAY_TITLE,MediaMetadata.METADATA_KEY_TITLE,MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION}){String s=metadata.getString(key);if(s!=null && !s.isEmpty())return s;}return null;}
    private void showFace(AppTileBinding b,boolean live,boolean animate){for(int i=0;i<b.front.getChildCount();i++)if(b.front.getChildAt(i) instanceof LogoSweepView)((LogoSweepView)b.front.getChildAt(i)).setFaceVisible(!live);b.front.animate().cancel();b.back.animate().cancel();if(animate){b.front.animate().alpha(live?0:1).translationY(live?-dp(8):0).setDuration(350).start();b.back.animate().alpha(live?1:0).translationY(live?0:dp(8)).setDuration(350).start();}else{b.front.setAlpha(live?0:1);b.front.setTranslationY(0);b.back.setAlpha(live?1:0);b.back.setTranslationY(0);}}
    private void updateAppLiveTiles(){
        for(AppTileBinding b:appTileBindings){NowPlayingService.Snapshot snapshot=NowPlayingService.snapshot(b.app.pkg);
            if(snapshot==null || snapshot.metadata==null){if(b.hasLive){b.hasLive=false;b.back.removeAllViews();showFace(b,false,true);}continue;}
            String title=mediaTitle(snapshot.metadata),artist=snapshot.metadata.getString(MediaMetadata.METADATA_KEY_ARTIST);if(title==null && (artist==null || artist.isEmpty()))continue;
            b.hasLive=true;b.playing=snapshot.active && snapshot.state==PlaybackState.STATE_PLAYING;
            String signature=snapshot.metadata.hashCode()+":"+snapshot.state+":"+snapshot.active;if(signature.equals(b.signature))continue;b.signature=signature;b.back.removeAllViews();
            Bitmap art=snapshot.metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);if(art==null)art=snapshot.metadata.getBitmap(MediaMetadata.METADATA_KEY_ART);if(art==null)art=snapshot.metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            if(art!=null){ImageView cover=new ImageView(this);cover.setImageBitmap(art);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);b.back.addView(cover,new FrameLayout.LayoutParams(-1,-1));View shade=new View(this);shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0x55000000,0xdd000000}));b.back.addView(shade,new FrameLayout.LayoutParams(-1,-1));}
            if(b.size==1){ImageView icon=new ImageView(this);icon.setImageDrawable(b.app.icon);FrameLayout.LayoutParams ip=new FrameLayout.LayoutParams(dp(25),dp(25),Gravity.CENTER);b.back.addView(icon,ip);TextView mark=text(b.playing?"\u25b6":"\u2016",10);FrameLayout.LayoutParams mp=new FrameLayout.LayoutParams(-2,-2,Gravity.RIGHT|Gravity.BOTTOM);mp.rightMargin=dp(4);mp.bottomMargin=dp(3);b.back.addView(mark,mp);}
            else{String state=!snapshot.active?"last played":snapshot.state==PlaybackState.STATE_PAUSED?"paused":"now playing";TextView heading=text(state,10);heading.setPadding(dp(8),dp(7),0,0);b.back.addView(heading,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
                LinearLayout caption=new LinearLayout(this);caption.setOrientation(LinearLayout.VERTICAL);caption.setPadding(dp(8),0,dp(8),dp(7));TextView track=text(title==null?b.app.label:title,b.size==4?21:14);track.setMaxLines(b.size==4?4:2);track.setEllipsize(android.text.TextUtils.TruncateAt.END);caption.addView(track);if(artist!=null && !artist.isEmpty()){TextView creator=text(artist,11);creator.setSingleLine(true);creator.setEllipsize(android.text.TextUtils.TruncateAt.END);caption.addView(creator);}TextView appName=text(b.app.label,10);caption.addView(appName);b.back.addView(caption,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));}
            b.tile.setContentDescription(b.app.label+", "+(b.playing?"now playing":"recent playback")+", "+(title==null?"":title));showFace(b,true,true);
        }
    }
    @Override public void onBackPressed() { if(launchTransition!=null && launchTransition.isRunning()){launchTransition.cancel();launchTransition=null;return;}if(appsPage){appsPage=false;focusedPackage=null;render();}else if(initialFocus!=null)initialFocus.requestFocus(); }
    @Override public boolean onKeyDown(int key,KeyEvent e) { if(launchTransition!=null && launchTransition.isRunning()){if(key==KeyEvent.KEYCODE_BACK){launchTransition.cancel();launchTransition=null;}return true;}if(key==KeyEvent.KEYCODE_MENU || key==KeyEvent.KEYCODE_GUIDE){if(e.getRepeatCount()==0)settingsMenu();return true;}if(RemoteButtons.index(key)>=0 && e.getRepeatCount()==0 && RemoteButtons.perform(this,key))return true;return super.onKeyDown(key,e); }
}



