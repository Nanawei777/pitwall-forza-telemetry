package io.pitwall.fmtelemetry;

import android.content.*;
import android.net.*;
import android.webkit.JavascriptInterface;
import java.io.*;
import java.net.Inet4Address;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import io.pitwall.fmtelemetry.LapTracker.Lap;

/** Narrow RPC boundary between the local interface and telemetry/storage services. */
final class PitBridge {
    final MainActivity host;
    final SharedPreferences prefs;
    final DriveState drive;
    final LapStore db;
    final ForzaCatalog catalog;
    final MapService maps;
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Map<Long,Lap> rows=new LinkedHashMap<>();
    private LapStore.CleanupPlan plan;
    private List<Lap> pending;
    private volatile boolean demo;
    private boolean running;
    private final Set<String> pictures=new HashSet<>();
    PitBridge(MainActivity host){
        this.host=host;
        prefs=host.getSharedPreferences("settings",0);
        db=new LapStore(host);
        catalog=new ForzaCatalog(host.getResources());
        maps=new MapService(host,db);
        drive=new DriveState(db,prefs.getBoolean("record",true),prefs.getBoolean("record_details",true),()->{});
        try{Collections.addAll(pictures,host.getAssets().list("car-top"));}catch(IOException ignored){}
    }
    synchronized void start(){running=true;restart();}
    synchronized void stop(){running=false;drive.stop();}
    void close(){worker.execute(db::close);worker.shutdown();}
    private synchronized void restart(){
        if(!running)return;
        if(demo)drive.startDemo();else drive.listen(prefs.getInt("port",5300),prefs.getInt("game",0));
    }
    @JavascriptInterface public void full(boolean value){host.runOnUiThread(()->host.bars(value));}
    @JavascriptInterface public void source(boolean enabled){demo=enabled;restart();}
    @JavascriptInterface public void option(String key,int value){
        if(key.equals("game")&&(value==0||value==7||value==8||Telemetry.horizon(value))){
            prefs.edit().putInt(key,value).apply();demo=false;restart();return;
        }
        if(key.equals("port")&&value>0&&value<65536){prefs.edit().putInt(key,value).apply();restart();return;}
        boolean enabled=value==1;
        if(key.equals("record")) drive.record(enabled);
        else if(key.equals("record_details")) drive.recordDetails(enabled);
        else if(!key.equals("slip_glow")&&!key.equals("shift_glow"))return;
        prefs.edit().putBoolean(key,enabled).apply();
    }
    @JavascriptInterface public String config(){return new JSONObject(prefs.getAll()).toString();}
    @JavascriptInterface public boolean save(String value){
        if(!prefs.edit().putString("pitwall.ui.1",value).commit())return false;
        // Only prune private dashboard copies after all profiles have been committed.
        worker.execute(()->{
            try{
                JSONArray profiles=new JSONObject(value).getJSONArray("items");
                Set<String> used=new HashSet<>();
                for(int i=0;i<profiles.length();i++){
                    JSONObject bg=profiles.getJSONObject(i).optJSONObject("background");
                    if(bg!=null && bg.has("id"))used.add("background-"+bg.getInt("id")+".png");
                }
                File[] files=host.getFilesDir().listFiles();
                if(files!=null)for(File file:files){
                    String name=file.getName();
                    if(name.matches("background-[0-9]+[.]png")&&!used.contains(name))file.delete();
                }
            }catch(JSONException ignored){}
        });
        return true;
    }
    @JavascriptInterface public void media(String kind,int id){
        if(kind.equals("car")||kind.equals("aerial")||kind.equals("background")||kind.equals("export"))host.runOnUiThread(()->host.choose(kind,id));
    }
    @JavascriptInterface public String customCars(){
        JSONArray result=new JSONArray();
        String[] entries=host.getFilesDir().list();
        if(entries!=null)for(String filename:entries){
            if(!filename.matches("car-top-(-1|[1-9][0-9]{0,9})[.]png")) continue;
            try{
                int id=Integer.parseInt(filename.substring(8,filename.length()-4));
                int game=id/10000000;
                String label=game==7||game==8?display(id):id==-1?"旧版通用车图":Telemetry.horizon(game)
                        ?Telemetry.horizonCar(-game,id):catalog.carName(id);
                result.put(new JSONArray().put(id).put(label));
            }catch(NumberFormatException ignored){}
        }
        return result.toString();
    }
    @JavascriptInterface public boolean resetCar(int id){
        if(id<=0 && id!=-1)return false;
        File file=new File(host.getFilesDir(),"car-top-"+id+".png");
        try{
            new android.util.AtomicFile(file).delete();
            return !file.exists()&&!new File(file.getPath()+".bak").exists();
        }catch(SecurityException denied){return false;}
    }
    @JavascriptInterface public String photo(int id){
        if(new File(host.getFilesDir(),"car-top-"+id+".png").exists())return "自定义图";
        return pictures.contains(id+".png")?"车型图":"默认图";
    }
    @JavascriptInterface public String address(){
        ConnectivityManager cm=(ConnectivityManager)host.getSystemService(Context.CONNECTIVITY_SERVICE);
        Set<String> result=new LinkedHashSet<>();
        for(Network n:cm.getAllNetworks()){
            NetworkCapabilities c=cm.getNetworkCapabilities(n);
            LinkProperties p=cm.getLinkProperties(n);
            if(p==null||c==null||!(c.hasTransport(1)||c.hasTransport(3)))continue;
            for(LinkAddress a:p.getLinkAddresses())if(a.getAddress() instanceof Inet4Address)result.add(a.getAddress().getHostAddress());
        }
        return result.isEmpty()?"未找到局域网 IPv4":String.join("  ·  ",result);
    }
    static JSONArray vector(float... values){
        JSONArray a=new JSONArray();
        for(float f:values)a.put(Float.isFinite(f)?(Object)f:JSONObject.NULL);
        return a;
    }
    private String display(int id){
        if(id==-7||id==70000001)return id<0?"BeamNG.drive":"OutGauge";
        return prefs.getString("n4."+id,id<0?"AC EVO · 赛道 #"+(-id%10000000):"车辆 #"+(id%10000000));
    }
    private void remember(int id,String name){
        if(!name.isEmpty()&&!name.equals(prefs.getString("n4."+id,"")))prefs.edit().putString("n4."+id,name).apply();
    }
    @JavascriptInterface public String frame(){
        DriveState.Snapshot s=drive.snapshot(false);
        Telemetry f=s.frame;
        JSONArray a=new JSONArray().put(s.status).put(s.frozen).put(demo).put(drive.liveTireSlip()).put(s.revision);
        if(f!=null){
            boolean fh=Telemetry.horizon(-f.track);
            boolean n4=f.track==-7||f.track/10000000==-8;
            if(n4){if(!f.circuit.isEmpty())remember(f.track,"AC EVO · "+f.circuit);remember(f.car,f.model);}
            a.put(n4?display(f.track):fh?Telemetry.gameName(f.track):catalog.liveTrackName(f.track)).put(n4?display(f.car):fh?("车辆 #"+(f.car>0?String.valueOf(f.car%10000000):"未知")):catalog.liveCarName(f.car)).put(f.car).put(f.timestamp)
             .put(vector(f.speed,f.gear,f.rpm,f.power,f.torque,f.fuel,f.throttle/255f,f.brake/255f,
                 f.steeringInput(),f.lateral,f.longitudinal,f.totalG(),f.currentLap,f.lastLap,f.bestLap,
                 f.maxRpm,f.track==-7?Float.NaN:f.lap+1,n4&&f.place==0?Float.NaN:f.place,f.track,f.n4Line,f.shiftHint));
            for(Telemetry.Wheel w:f.wheels)a.put(vector(w.temperature,w.treadRemaining(),w.slip,w.suspension,w.onKerb?1:0));
        }
        return a.toString();
    }
    @JavascriptInterface public synchronized String list(){
        rows.clear();
        JSONArray out=new JSONArray();
        for(Lap l:demo?drive.demoHistory():db.find(false,Collections.emptySet(),Collections.emptySet(),-1)){
            if(!demo)rows.put(l.id,l);
            out.put(new JSONArray().put(l.id).put(l.track).put(l.car).put(l.number).put(l.milliseconds)
                    .put(l.recordedAt).put(l.sampleCount).put(l.completeLog).put(l.estimated)
                    .put(l.track/10000000==-8?display(l.track):Telemetry.horizon(-l.track)?Telemetry.gameName(l.track)+" · 布局不支持":catalog.trackName(l.track))
                    .put(l.track/10000000==-8?display(l.car):Telemetry.horizon(-l.track)?Telemetry.horizonCar(l.track,l.car):catalog.carName(l.car))
                    .put(l.carClass).put(l.pi));
        }
        return out.toString();
    }
    static Set<Integer> ids(JSONArray items)throws JSONException {
        Set<Integer> result=new HashSet<>();
        for(int i=0;i<items.length();i++)result.add(items.getInt(i));
        return result;
    }
    @JavascriptInterface public synchronized int prepare(String type,String selection){
        plan=null;pending=null;if(demo)return 0;
        try{
            JSONArray a=new JSONArray(selection);
            if(type.equals("selected")){
                List<Lap> filtered=new ArrayList<>();
                for(int i=0;i<a.length();i++){Lap l=rows.get(a.getLong(i));if(l!=null)filtered.add(l);}
                pending=filtered;return filtered.size();
            }
            plan=db.previewCleanup(LapStore.Cleanup.valueOf(type),ids(a.getJSONArray(0)),ids(a.getJSONArray(1)));
            return (int)plan.count;
        }catch(Exception e){return -1;}
    }
    @JavascriptInterface public synchronized int apply(){
        if(demo)return -1;
        try{return pending!=null?db.deleteSelected(pending):plan!=null?db.clean(plan):-1;}
        catch(Exception e){return -1;}finally{pending=null;plan=null;}
    }
    @JavascriptInterface public String tracks(){
        JSONArray out=new JSONArray();
        for(ForzaCatalog.Entry e:catalog.entries(true))out.put(new JSONArray().put(e.id).put(e.name));
        return out.toString();
    }
    @JavascriptInterface public synchronized String data(long id,long reference){
        try{
            Lap l=rows.get(id);
            LapLog log=db.loadLog(l);
            if(log==null)return "null";
            StringBuilder b=new StringBuilder("[");
            samples(b,log);
            b.append(',').append(vector(log.meters));
            Lap ref=rows.get(reference);
            if(ref!=null && l.track>=0 && l.track==ref.track && ref.id!=id){
                LapLog r=db.loadLog(ref);
                float[] positions=r==null?null:log.align(r);
                if(positions!=null){b.append(',');samples(b,r);b.append(',').append(vector(positions));}
            }
            return b.append(']').toString();
        }catch(Exception e){return "null";}
    }
    static void samples(StringBuilder b,LapLog log){
        b.append('[');
        for(int i=0;i<log.values.length;i++){
            if(i!=0)b.append(',');
            b.append('[');
            for(float f:log.values[i]){if(Float.isFinite(f))b.append(f);else b.append("null");b.append(',');}
            b.append(i>0&&log.hasGap(i-1,i)?1:0).append(']');
        }
        b.append(']');
    }
    @JavascriptInterface public synchronized String map(int track,long id,boolean retry){
        try{return maps.load(track,rows.get(id),retry).toString();}
        catch(Exception e){return "{\"label\":\"无可用底图 · 仅显示实跑走线\"}";}
    }
    @JavascriptInterface public synchronized boolean calibrate(long left,long right){
        try{
            Lap a=rows.get(left),b=rows.get(right);
            if(a==null||b==null||a==b||a.track<0||a.track!=b.track||!a.completeLog||!b.completeLog)return false;
            db.saveTrackLayout(a.track,TrackLayout.calibrate(db.loadLog(a),db.loadLog(b)));
            return true;
        }catch(Exception e){return false;}
    }
}
