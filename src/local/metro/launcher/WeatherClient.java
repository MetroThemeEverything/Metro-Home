package local.metro.launcher;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;

/** Optional weather for a location explicitly selected by the user. */
final class WeatherClient {
    static final class Day{final String date;final double high,low;final int code;Day(String d,double h,double l,int c){date=d;high=h;low=l;code=c;}}
    static final class Weather {
        final double temperature,feels,high,low;final int code;final boolean isDay;final long fetched;final Day[] forecast;
        Weather(JSONObject root,long timestamp)throws JSONException{JSONObject current=root.getJSONObject("current"),daily=root.getJSONObject("daily");temperature=current.getDouble("temperature_2m");feels=current.getDouble("apparent_temperature");code=current.getInt("weather_code");isDay=current.optInt("is_day",1)==1;high=daily.getJSONArray("temperature_2m_max").getDouble(0);low=daily.getJSONArray("temperature_2m_min").getDouble(0);fetched=timestamp;
            JSONArray dates=daily.getJSONArray("time"),codes=daily.optJSONArray("weather_code");int count=codes==null?0:Math.min(3,dates.length()-1);forecast=new Day[count];for(int i=0;i<count;i++){int day=i+1;forecast[i]=new Day(dates.getString(day),daily.getJSONArray("temperature_2m_max").getDouble(day),daily.getJSONArray("temperature_2m_min").getDouble(day),codes.getInt(day));}}
    }

    static final class Location {
        final String label;final double latitude,longitude;
        Location(JSONObject value)throws JSONException {
            label=value.getString("name")+", "+value.optString("admin1",value.optString("country",""))+" "+value.optString("country_code","");
            latitude=value.getDouble("latitude");longitude=value.getDouble("longitude");
            if(latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180)throw new JSONException("Invalid coordinates");
        }
    }
    interface LocationsCallback {void complete(List<Location> locations,String error);}
    private static WeatherClient instance;
    static synchronized WeatherClient get(Context context){if(instance==null)instance=new WeatherClient(context.getApplicationContext());return instance;}
    private final SharedPreferences prefs;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    volatile Weather weather;volatile String error;private boolean busy;private long attempted;
    private WeatherClient(Context context){prefs=context.getSharedPreferences("tiles",Context.MODE_PRIVATE);String json=prefs.getString("weatherCache",null);if(json!=null)try{weather=new Weather(new JSONObject(json),prefs.getLong("weatherFetched",0));}catch(JSONException ignored){}}
    String label(){return prefs.getString("weatherLocationLabel","Choose weather location");}
    boolean hasLocation(){return prefs.contains("weatherLatitude") && prefs.contains("weatherLongitude");}
    synchronized void select(Location location){
        prefs.edit().putString("weatherLocationLabel",location.label).putString("weatherLatitude",Double.toString(location.latitude)).putString("weatherLongitude",Double.toString(location.longitude)).putBoolean("weatherEnabled",true).remove("weatherCache").remove("weatherFetched").apply();
        weather=null;error=null;attempted=0;
    }
    void search(String value,LocationsCallback callback){
        final String query=value.trim();if(query.length()<3 || query.length()>80){callback.complete(Collections.emptyList(),"Enter a city or postal code (3-80 characters).");return;}
        worker.execute(()->{
            List<Location> locations=new ArrayList<>();String problem=null;
            try {
                String address="https://geocoding-api.open-meteo.com/v1/search?name="+URLEncoder.encode(query,"UTF-8")+"&count=6&language=en&format=json";
                JSONArray values=new JSONObject(download(address)).optJSONArray("results");
                if(values!=null)for(int i=0;i<Math.min(values.length(),6);i++)locations.add(new Location(values.getJSONObject(i)));
                if(locations.isEmpty())problem="No locations found. Try a nearby city name.";
            }catch(IOException|JSONException e){problem="Location search unavailable. Try again later.";}
            final String errorText=problem;main.post(()->callback.complete(locations,errorText));
        });
    }
    private String endpoint(){return "https://api.open-meteo.com/v1/forecast?latitude="+prefs.getString("weatherLatitude","")+"&longitude="+prefs.getString("weatherLongitude","")+"&current=temperature_2m,apparent_temperature,is_day,weather_code&daily=temperature_2m_max,temperature_2m_min,weather_code&temperature_unit=fahrenheit&timezone=auto&forecast_days=4";}
    synchronized void refresh(boolean force,Runnable callback){
        if(!prefs.getBoolean("weatherEnabled",false) || !hasLocation() || busy)return;
        long now=System.currentTimeMillis();if(!force && ((weather!=null && weather.forecast.length==3 && now-weather.fetched<45*60*1000L) || now-attempted<5*60*1000L))return;
        final String address=endpoint();busy=true;attempted=now;
        worker.execute(()->{
            try {
                String json=download(address);long fetched=System.currentTimeMillis();Weather result=new Weather(new JSONObject(json),fetched);
                synchronized(this){if(!address.equals(endpoint()))return;prefs.edit().putString("weatherCache",json).putLong("weatherFetched",fetched).apply();weather=result;error=null;}
            }catch(IOException|JSONException e){error="Weather update unavailable";}finally{synchronized(this){busy=false;}main.post(callback);}
        });
    }
    private static String download(String address)throws IOException {
        URL url=new URL(address);String host=url.getHost();
        if(!"https".equals(url.getProtocol()) || !("api.open-meteo.com".equals(host)||"geocoding-api.open-meteo.com".equals(host)))throw new IOException("Unsupported weather endpoint");
        HttpsURLConnection connection=(HttpsURLConnection)url.openConnection();connection.setConnectTimeout(10000);connection.setReadTimeout(10000);connection.setInstanceFollowRedirects(false);connection.setUseCaches(false);connection.setRequestProperty("Accept","application/json");connection.setRequestProperty("User-Agent","MetroHome/1.6");
        try {
            if(connection.getResponseCode()!=200)throw new IOException("Weather provider unavailable");
            ByteArrayOutputStream buffer=new ByteArrayOutputStream();try(InputStream stream=connection.getInputStream()){byte[] block=new byte[4096];int count;while((count=stream.read(block))!=-1){if(buffer.size()+count>131072)throw new IOException("Unexpected weather response");buffer.write(block,0,count);}}
            return buffer.toString("UTF-8");
        }finally{connection.disconnect();}
    }
    static String condition(int code){if(code==0)return "clear skies";if(code<=3)return code==3?"overcast":"partly cloudy";if(code==45 || code==48)return "fog";if(code>=51 && code<=57)return "drizzle";if(code>=61 && code<=67)return "rain";if(code>=71 && code<=77)return "snow";if(code>=80 && code<=82)return "rain showers";if(code==85 || code==86)return "snow showers";if(code>=95)return "thunderstorms";return "weather";}
    static String glyph(int code){if(code==0)return "\u2600";if(code<=3)return "\u2601";if(code>=71 && code<=77 || code==85 || code==86)return "\u2744";if(code>=51)return "\u2602";return "\u2601";}

}