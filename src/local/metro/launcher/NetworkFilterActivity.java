package local.metro.launcher;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.net.VpnService;
import android.os.*;
import android.widget.*;
import java.net.*;
import java.util.Arrays;

/** Remote-friendly controls; this activity has no separate app-drawer icon. */
public final class NetworkFilterActivity extends Activity {
    private TextView status;private Button toggle,resume,test;private boolean checking;private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable refresh=new Runnable(){public void run(){update();handler.postDelayed(this,1000);}};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);if(getIntent().getBooleanExtra("stop_filter",false)){getIntent().removeExtra("stop_filter");NetworkFilterService.stop(this);}
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(48,28,48,24);panel.setBackgroundColor(0xff101923);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(0xff101923);scroll.addView(panel);setContentView(scroll);
        TextView heading=new TextView(this);heading.setText("Network filtering");heading.setTextSize(29);heading.setTextColor(Color.WHITE);panel.addView(heading);
        status=new TextView(this);status.setTextSize(17);status.setTextColor(Color.WHITE);status.setPadding(0,16,0,18);panel.addView(status);
        toggle=button(panel,"Enable filtering",()->{if(NetworkFilterService.running || getSharedPreferences(NetworkFilterService.PREFS,MODE_PRIVATE).getBoolean(NetworkFilterService.ENABLED,false)){NetworkFilterService.stop(this);update();}else consent();});
        resume=button(panel,"",()->{android.content.SharedPreferences p=getSharedPreferences(NetworkFilterService.PREFS,MODE_PRIVATE);p.edit().putBoolean(NetworkFilterService.RESUME,!p.getBoolean(NetworkFilterService.RESUME,true)).apply();update();});
        test=button(panel,"Check filtering",this::check);
        button(panel,"Rule and privacy",()->new AlertDialog.Builder(this).setTitle("Local DNS filtering").setMessage("Filters DNS for certain video streaming services and this launcher. Only configured apps are affected; other apps keep their normal DNS connection.\n\nOne experimental hostname is blocked:\n"+DnsWire.BLOCKED_HOST+"\n\nThe original network's DNS servers resolve all other names. No remote VPN server, traffic logs, browsing history, analytics, or downloaded lists. Only session counters stay in RAM. It does not inspect or decrypt video, hide your IP, or guarantee ad removal. Apps using their own encrypted DNS can bypass DNS rules.\n\nThe rule was tested on one Onn box. If playback fails, choose Stop filtering. Android keeps its normal VPN consent and status indicator. Only one VPN can be active at a time.\n\nBased on community DNS-filtering research. Source credits accompany the release. The integrated implementation is separate from personalDNSfilter.").setPositiveButton("Close",null).show());
        button(panel,"Back to Home",this::finish);toggle.requestFocus();update();
    }
    private Button button(LinearLayout panel,String name,Runnable action){Button button=new Button(this);button.setText(name);button.setAllCaps(false);button.setTextSize(17);button.setOnClickListener(v->action.run());panel.addView(button,new LinearLayout.LayoutParams(-1,-2));return button;}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);if(intent.getBooleanExtra("stop_filter",false)){intent.removeExtra("stop_filter");NetworkFilterService.stop(this);}update();}
    private void update(){
        boolean desired=getSharedPreferences(NetworkFilterService.PREFS,MODE_PRIVATE).getBoolean(NetworkFilterService.ENABLED,false);
        status.setText((NetworkFilterService.running?"Running locally":desired?"Starting...":"Off")+"  ·  Streaming-service DNS filter\nBlocked: "+NetworkFilterService.blockedCount.get()+"   Forwarded: "+NetworkFilterService.allowedCount.get()+"   Failed: "+NetworkFilterService.failureCount.get()+(NetworkFilterService.error==null?"":"\n"+NetworkFilterService.error));
        toggle.setText(NetworkFilterService.running || desired?"Stop filtering":"Enable filtering");resume.setText("Resume when Home opens: "+(getSharedPreferences(NetworkFilterService.PREFS,MODE_PRIVATE).getBoolean(NetworkFilterService.RESUME,true)?"On":"Off"));test.setEnabled(NetworkFilterService.running && !checking);
    }
    private void consent(){
        new AlertDialog.Builder(this).setTitle("Enable local network filtering?").setMessage("Metro Home uses Android's VPN interface to filter DNS requests for certain video streaming services and this launcher, to try to reduce advertising. The selected hostname is blocked locally; other DNS queries go to your existing network DNS servers. No DNS logs are saved or uploaded, and video traffic is not routed through a remote VPN.\n\nThis replaces any currently active VPN. The experimental rule can stop working or cause playback errors. You can stop filtering here or from its Android notification. It resumes when Home opens while enabled.\n\nContinue to Android's connection permission screen?").setPositiveButton("Continue",(d,n)->{
            Intent prepare=VpnService.prepare(this);if(prepare!=null)startActivityForResult(prepare,71);else startFilter();
        }).setNegativeButton("Cancel",null).show();
    }
    private void startFilter(){if(Build.VERSION.SDK_INT>=33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},72);NetworkFilterService.start(this);}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==71 && result==RESULT_OK)startFilter();update();}
    private void check(){
        checking=true;test.setEnabled(false);new Thread(()->{
            String result;
            try{
                boolean passed=true;
                for(boolean ipv6:new boolean[]{false,true}){
                    byte[] blocked=lookup(DnsWire.BLOCKED_HOST,ipv6?3:1,ipv6),normal=lookup("example.com",ipv6?4:2,ipv6);
                    int bytes=ipv6?16:4;boolean zero=blocked.length>=bytes;for(int i=blocked.length-bytes;i<blocked.length;i++)zero&=blocked[i]==0;
                    passed&=zero && DnsWire.u16(blocked,6)==1 && (DnsWire.u16(normal,2)&15)==0 && DnsWire.u16(normal,6)>0;
                }
                result=passed?"Local blocking and ordinary DNS passed for IPv4 and IPv6. This does not verify streaming-service ad removal.":"A DNS check failed. Stop filtering if playback is affected.";
            }catch(Exception e){result="DNS check could not finish. Stop filtering if your connection is affected.";}
            final String message=result;handler.post(()->{checking=false;if(!isFinishing() && !isDestroyed())new AlertDialog.Builder(this).setTitle("Filtering check").setMessage(message).setPositiveButton("Close",null).show();update();});
        },"metro-dns-check").start();
    }
    private byte[] lookup(String host,int id,boolean ipv6)throws Exception{
        byte[] query=DnsWire.query(host,ipv6?28:1,id);try(DatagramSocket socket=new DatagramSocket()){
            socket.setSoTimeout(7000);socket.connect(InetAddress.getByName(ipv6?NetworkFilterService.DNS6:NetworkFilterService.DNS4),53);socket.send(new DatagramPacket(query,query.length));byte[] data=new byte[8192];DatagramPacket reply=new DatagramPacket(data,data.length);socket.receive(reply);byte[] answer=Arrays.copyOf(data,reply.getLength());if(!DnsWire.validAnswer(query,answer))throw new java.io.IOException("Invalid reply");return answer;
        }
    }
    @Override protected void onResume(){super.onResume();handler.post(refresh);}
    @Override protected void onPause(){handler.removeCallbacks(refresh);super.onPause();}
}
