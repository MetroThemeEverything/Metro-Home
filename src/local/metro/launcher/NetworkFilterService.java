package local.metro.launcher;

import android.app.*;
import android.content.*;
import android.net.*;
import android.os.*;
import android.system.OsConstants;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** Opt-in local DNS filter. No remote tunnel, traffic logs, or blocklist downloads. */
public final class NetworkFilterService extends VpnService {
    static final String PREFS="network_filter",ENABLED="enabled",RESUME="resume_with_home";
    static final String DNS4="10.88.0.2",DNS6="fd88:6d65:7472::2",PRIME="com.amazon.amazonvideo.livingroom";
    private static final String STOP="local.metro.launcher.STOP_NETWORK_FILTER",CHANNEL="metro_network_filter";
    static volatile boolean running;static volatile String error;private static volatile NetworkFilterService instance;
    static final AtomicLong allowedCount=new AtomicLong(),blockedCount=new AtomicLong(),failureCount=new AtomicLong();
    private volatile boolean closing;
    private ParcelFileDescriptor tunnel;private FileOutputStream output;private Thread reader;
    private ThreadPoolExecutor workers;private final Object outputLock=new Object();
    private final Set<Closeable> sockets=Collections.newSetFromMap(new ConcurrentHashMap<Closeable,Boolean>());
    private ConnectivityManager connectivity;
    private volatile Network upstream;private volatile List<InetAddress> resolvers=Collections.emptyList();
    private final ConnectivityManager.NetworkCallback networks=new ConnectivityManager.NetworkCallback(){
        @Override public void onAvailable(Network n){refreshNetwork();}
        @Override public void onLost(Network n){refreshNetwork();}
        @Override public void onLinkPropertiesChanged(Network n,LinkProperties p){refreshNetwork();}
    };
    static void resumeIfEnabled(Context context){
        android.content.SharedPreferences p=context.getSharedPreferences(PREFS,MODE_PRIVATE);
        if(!running && p.getBoolean(ENABLED,false) && p.getBoolean(RESUME,true) && VpnService.prepare(context)==null)start(context);
    }
    static void start(Context c){
        c.getSharedPreferences(PREFS,MODE_PRIVATE).edit().putBoolean(ENABLED,true).apply();
        try{c.startForegroundService(new Intent(c,NetworkFilterService.class));}
        catch(RuntimeException e){c.getSharedPreferences(PREFS,MODE_PRIVATE).edit().putBoolean(ENABLED,false).apply();error="Could not start filtering. Open this screen and try again.";}
    }
    static void stop(Context c){
        c.getSharedPreferences(PREFS,MODE_PRIVATE).edit().putBoolean(ENABLED,false).apply();
        NetworkFilterService current=instance;
        if(current!=null){current.closeTunnel();current.stopSelf();}else c.stopService(new Intent(c,NetworkFilterService.class));
    }
    @Override public void onCreate(){super.onCreate();instance=this;}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if((intent!=null && STOP.equals(intent.getAction())) || !getSharedPreferences(PREFS,MODE_PRIVATE).getBoolean(ENABLED,false)){stop(this);stopSelf();return START_NOT_STICKY;}
        if(running)return START_STICKY;
        try{showNotification();openTunnel();return START_STICKY;}
        catch(Exception e){error="Filtering could not start. Your normal connection remains available.";getSharedPreferences(PREFS,MODE_PRIVATE).edit().putBoolean(ENABLED,false).apply();closeTunnel();stopSelf();return START_NOT_STICKY;}
    }
    private void showNotification(){
        NotificationManager manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,"Network filtering",NotificationManager.IMPORTANCE_LOW));
        Intent settings=new Intent(this,MainActivity.class).putExtra("show_network_filter",true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent open=PendingIntent.getActivity(this,70,settings,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,71,new Intent(this,NetworkFilterService.class).setAction(STOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification notification=new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_lock_lock).setContentTitle("Metro Home network filtering")
                .setContentText("Local DNS filtering for certain video streaming services.").setContentIntent(open).setOngoing(true).setCategory(Notification.CATEGORY_SERVICE)
                .addAction(new Notification.Action.Builder(null,"Stop filtering",stop).build()).build();
        startForeground(70,notification);
    }
    private synchronized void refreshNetwork(){
        if(connectivity==null || closing)return;
        for(Network n:connectivity.getAllNetworks()){
            NetworkCapabilities caps=connectivity.getNetworkCapabilities(n);LinkProperties links=connectivity.getLinkProperties(n);
            if(caps==null || links==null || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))continue;
            List<InetAddress> dns=new ArrayList<>(links.getDnsServers());
            if(!dns.isEmpty()){upstream=n;resolvers=Collections.unmodifiableList(dns);if(running)setUnderlyingNetworks(new Network[]{n});return;}
        }
        upstream=null;resolvers=Collections.emptyList();
    }
    private void openTunnel()throws Exception{
        if(prepare(this)!=null)throw new IOException("VPN consent required");
        closing=false;connectivity=getSystemService(ConnectivityManager.class);refreshNetwork();
        if(upstream==null || resolvers.isEmpty())throw new IOException("No underlying DNS server");
        Builder builder=new Builder().setSession("Metro Home network filtering").setBlocking(true).setMtu(32767)
                .addAddress("10.88.0.1",32).addDnsServer(DNS4).addRoute(DNS4,32)
                .addAddress("fd88:6d65:7472::1",128).addDnsServer(DNS6).addRoute(DNS6,128)
                .allowFamily(OsConstants.AF_INET).allowFamily(OsConstants.AF_INET6)
                .addAllowedApplication(getPackageName());
        try{builder.addAllowedApplication(PRIME);}catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
        for(InetAddress dns:resolvers)builder.addRoute(dns,dns.getAddress().length==4?32:128);
        if(Build.VERSION.SDK_INT>=29)builder.setMetered(false);
        builder.setConfigureIntent(PendingIntent.getActivity(this,72,new Intent(this,NetworkFilterActivity.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        builder.setUnderlyingNetworks(new Network[]{upstream});tunnel=builder.establish();if(tunnel==null)throw new IOException("VPN not established");
        output=new FileOutputStream(tunnel.getFileDescriptor());
        workers=new ThreadPoolExecutor(1,3,30,TimeUnit.SECONDS,new ArrayBlockingQueue<Runnable>(32),r->{Thread t=new Thread(r,"metro-dns-worker");t.setDaemon(true);return t;});workers.allowCoreThreadTimeOut(true);
        allowedCount.set(0);blockedCount.set(0);failureCount.set(0);error=null;running=true;
        connectivity.registerNetworkCallback(new NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(),networks);
        reader=new Thread(this::readPackets,"metro-dns-reader");reader.setDaemon(true);reader.start();
    }
    private void readPackets(){
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        try(FileInputStream input=new FileInputStream(tunnel.getFileDescriptor())){
            byte[] buffer=new byte[65535];
            while(!closing){int count=input.read(buffer);if(count<0)break;DnsWire.Packet p=DnsWire.parsePacket(buffer,count);if(p==null)continue;
                try{workers.execute(()->resolve(p));}catch(RejectedExecutionException e){sendFailure(p);}
            }
        }catch(IOException|RuntimeException e){if(!closing){error="Filtering stopped. Open Network filtering to restart.";stopSelf();}}
    }
    private void resolve(DnsWire.Packet p){
        DnsWire.Question question=DnsWire.question(p.dns);
        if(DnsWire.blocked(question)){blockedCount.incrementAndGet();send(p,DnsWire.answer(p.dns,true));return;}
        Network network=upstream;List<InetAddress> dns=resolvers;
        if(network!=null)for(int i=0;i<Math.min(2,dns.size()) && !closing;i++){
            try{byte[] answer=forward(network,dns.get(i),p.dns);allowedCount.incrementAndGet();send(p,answer);return;}catch(IOException|RuntimeException ignored){}
        }
        sendFailure(p);
    }
    private byte[] forward(Network network,InetAddress dns,byte[] request)throws IOException{
        DatagramSocket socket=new DatagramSocket(null);sockets.add(socket);
        try{
            if(!protect(socket))throw new IOException("Could not protect DNS socket");network.bindSocket(socket);socket.connect(dns,53);socket.setSoTimeout(2000);
            socket.send(new DatagramPacket(request,request.length));
            byte[] buffer=new byte[65507];DatagramPacket packet=new DatagramPacket(buffer,buffer.length);socket.receive(packet);
            byte[] answer=Arrays.copyOf(buffer,packet.getLength());if(!DnsWire.validAnswer(request,answer))throw new IOException("Invalid DNS response");
            if((DnsWire.u16(answer,2)&0x0200)!=0)answer=forwardTcp(network,dns,request);
            if(answer.length>32700)throw new IOException("Oversized DNS response");return answer;
        }finally{sockets.remove(socket);socket.close();}
    }
    private byte[] forwardTcp(Network network,InetAddress dns,byte[] request)throws IOException{
        Socket socket=new Socket();sockets.add(socket);
        try{
            if(!protect(socket))throw new IOException("Could not protect DNS socket");network.bindSocket(socket);socket.connect(new InetSocketAddress(dns,53),2000);socket.setSoTimeout(2000);
            DataOutputStream out=new DataOutputStream(socket.getOutputStream());out.writeShort(request.length);out.write(request);out.flush();
            DataInputStream in=new DataInputStream(socket.getInputStream());int length=in.readUnsignedShort();if(length<12 || length>32700)throw new IOException("Invalid DNS length");
            byte[] answer=new byte[length];in.readFully(answer);if(!DnsWire.validAnswer(request,answer))throw new IOException("Invalid DNS response");return answer;
        }finally{sockets.remove(socket);try{socket.close();}catch(IOException ignored){}}
    }
    private void sendFailure(DnsWire.Packet p){failureCount.incrementAndGet();send(p,DnsWire.answer(p.dns,false));}
    private void send(DnsWire.Packet p,byte[] dns){
        if(dns==null || closing)return;
        try{byte[] packet=DnsWire.reply(p,dns);synchronized(outputLock){if(!closing && output!=null)output.write(packet);}}
        catch(IOException|RuntimeException ignored){}
    }
    private void closeTunnel(){
        closing=true;running=false;
        if(connectivity!=null)try{connectivity.unregisterNetworkCallback(networks);}catch(RuntimeException ignored){}
        if(tunnel!=null)try{tunnel.close();}catch(IOException ignored){}tunnel=null;
        for(Closeable socket:sockets)try{socket.close();}catch(IOException ignored){}sockets.clear();
        if(workers!=null)workers.shutdownNow();workers=null;
        synchronized(outputLock){output=null;}
        stopForeground(STOP_FOREGROUND_REMOVE);
    }
    @Override public void onRevoke(){getSharedPreferences(PREFS,MODE_PRIVATE).edit().putBoolean(ENABLED,false).apply();error="VPN access was revoked or another VPN was selected.";closeTunnel();stopSelf();}
    @Override public void onDestroy(){if(instance==this)instance=null;closeTunnel();super.onDestroy();}
}
