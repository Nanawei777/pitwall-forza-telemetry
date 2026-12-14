package io.pitwall.fmtelemetry;

import java.io.*;
import java.util.*;
import org.json.*;
import io.pitwall.fmtelemetry.LapTracker.Lap;
import static io.pitwall.fmtelemetry.PitBridge.vector;

/** Return the source and coordinate space together. Unmatched outlines never become world coordinates. */
final class MapService {
    final MainActivity host;
    final LapStore store;
    Map<Integer,TrackLayout> bundled;
    Map<Integer,PublishedTrackWidths> widths;
    MapService(MainActivity host,LapStore store){this.host=host;this.store=store;}
    synchronized void open() throws IOException{
        if(bundled==null)bundled=TrackLayoutPack.read(host.getAssets().open(TrackLayoutPack.FILE_NAME));
        if(widths==null)widths=PublishedTrackWidths.read(host.getAssets().open(PublishedTrackWidths.FILE_NAME));
    }
    Map<Integer,byte[]> export() throws IOException {
        open();
        Map<Integer,byte[]> result=new LinkedHashMap<>();
        for(Map.Entry<Integer,TrackLayout> e:bundled.entrySet())result.put(e.getKey(),e.getValue().encode());
        result.putAll(store.exportTrackLayouts());return result;
    }
    private MapAlignment match(TrackMap m,Lap l)throws IOException{
        LapLog log=store.loadLog(l);
        return log==null?null:StartMapAlignment.fit(m,log,log.alignmentStart(l.milliseconds/1000f));
    }
    JSONObject load(int id,Lap lap,boolean retry)throws Exception{
        open();
        JSONObject out=new JSONObject().put("world",true).put("photo",new File(host.getFilesDir(),"aerial-"+id+".png").exists());
        if(id<0)return out.put("label","旧版数据未提供布局 ID");
        TrackLayout layout=store.loadTrackLayout(id);
        String src="本机双侧标定";
        if(layout==null){layout=bundled.get(id);src="个人双侧标定 · 随包";}
        if(layout!=null){
            JSONArray lines=new JSONArray();
            TrackLayout.Section prev=null;
            for(TrackLayout.Section s:layout.sections){
                if(s!=null){
                    if(prev!=null&&!prev.connects(s))lines.put(JSONObject.NULL);
                    lines.put(vector(s.left.x,s.left.z,s.right.x,s.right.z,s.width));
                }else lines.put(JSONObject.NULL);
                prev=s;
            }
            return out.put("sections",lines).put("label",src).put("fixed",true);
        }
        TrackMap m;
        try{m=TrackMap.read(host.getAssets().open("track-maps/"+id+".bin"));}
        catch(FileNotFoundException noPack){
            try{m=TrackMap.readRealWidths(host.getAssets().open("real-track-widths/"+id+".csv"));}
            catch(FileNotFoundException noReference){return out.put("label","未附底图 · 仅显示实跑走线");}
        }
        if(!m.worldCoordinates){
            try{m=TrackMap.readRealWidths(host.getAssets().open("real-track-widths/"+id+".csv"));}
            catch(FileNotFoundException ignored){}
        }
        boolean world=m.worldCoordinates;
        src=m.realReference()?"现实逐段参考":m.measured()?"游戏双侧轨迹":"仅路线";
        if(!world&&lap!=null){
            MapAlignment fit=null;
            String key=(m.realReference()?"real_map_alignment_v1_":"map_alignment_v26_")+id;
            if(!retry){
                String[] v=host.getSharedPreferences("settings",0).getString(key,"").split(",");
                if(v.length==6)try{fit=new MapAlignment(Double.parseDouble(v[0]),Double.parseDouble(v[1]),Double.parseDouble(v[2]),
                        Double.parseDouble(v[3]),Double.parseDouble(v[4]),Double.parseDouble(v[5]));}catch(IllegalArgumentException ignored){}
            }
            if(fit==null)fit=match(m,lap);
            if(fit==null)for(Lap other:store.alignmentLaps(id,lap.id)){fit=match(m,other);if(fit!=null)break;}
            if(fit!=null){m=m.align(fit);src+=" · 已对齐";}
            else src+=" · 匹配失败，仅显示实跑";
        }
        float[][] paths=m.contours;
        if(!m.measured()&&m.guide()!=null)paths=new float[][]{m.guide()};
        boolean scale=!m.worldCoordinates;
        if(lap==null&&!m.measured()&&widths.containsKey(id)){
            PublishedTrackWidths w=widths.get(id);
            float[][] preview=w.preview(m);
            if(preview!=null){paths=preview;scale=false;src="等宽示意 · "+w.caption;}
        }
        JSONArray list=new JSONArray();
        for(float[] path:paths){
            float[] p=path.clone();
            if(scale)for(int i=0;i<p.length;i+=2){p[i]*=m.aspect;p[i+1]*=-1;}
            list.put(vector(p));
        }
        return out.put("paths",list).put("world",lap==null||m.worldCoordinates).put("fixed",world).put("label",src);
    }
}
