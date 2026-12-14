package io.pitwall.fmtelemetry;

import android.app.*;
import android.os.*;
import android.view.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.webkit.*;
import android.util.AtomicFile;
import java.io.*;
import java.util.*;
import org.json.JSONObject;

/** A local-only WebView. Only packaged UI resources and app-private images are addressable. */
public final class MainActivity extends Activity {
    private static final String ORIGIN="https://pitwall.invalid/";
    WebView web;
    PitBridge bridge;
    boolean immersive;
    int imageId;
    String kind;
    private String padding="0,0,0,0";

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        if(saved!=null){kind=saved.getString("kind"); imageId=saved.getInt("id");}
        Window window=getWindow();
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        window.setStatusBarColor(0xff090e14);
        window.setNavigationBarColor(0xff090e14);
        if(Build.VERSION.SDK_INT>=30) window.setDecorFitsSystemWindows(false);
        if(Build.VERSION.SDK_INT>=28){
            WindowManager.LayoutParams p=window.getAttributes();
            p.layoutInDisplayCutoutMode=Build.VERSION.SDK_INT>=30?3:1;
            window.setAttributes(p);
        }
        web=new WebView(this);
        web.setBackgroundColor(0xff090e14);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebSettings settings=web.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptEnabled(true);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setBlockNetworkLoads(true);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
                String url=r.getUrl().toString();
                if(url.startsWith(ORIGIN)){
                    String path=r.getUrl().getPath().substring(1);
                    try {
                        if(path.matches("(wheel-(gt|formula|rally)|finish-(carbon|ceramic|smoke))[.]png"))
                            return new WebResourceResponse("image/png",null,getAssets().open("ui/"+path));
                        if(path.matches("[a-zA-Z0-9_-]+\\.(js|css|html)")){
                            String type=path.endsWith("css")?"text/css":path.endsWith("js")?"application/javascript":"text/html";
                            return new WebResourceResponse(type,"utf-8",getAssets().open("ui/"+path));
                        }
                        if(path.matches("(car-top|aerial|background)--?[0-9]+")){
                            File file=new File(getFilesDir(),path+".png");
                            InputStream stream;
                            if(file.exists()) stream=new AtomicFile(file).openRead();
                            else if(path.startsWith("car-top-")){
                                try {stream=getAssets().open("car-top/"+path.substring(8)+".png");}
                                catch(IOException e) {
                                    File fallback=new File(getFilesDir(),"car-top--1.png");
                                    stream=fallback.exists()?new FileInputStream(fallback):getResources().openRawResource(R.drawable.su7_ultra_photo);
                                }
                            } else throw new FileNotFoundException();
                            return new WebResourceResponse("image/png",null,stream);
                        }
                    } catch(Exception ignored){}
                }
                return new WebResourceResponse("text/plain","utf-8",404,"Missing",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
            }
            @Override public void onPageFinished(WebView v,String url){notifyInsets();}
        });
        web.setWebChromeClient(new WebChromeClient(){
            @Override public boolean onConsoleMessage(ConsoleMessage m){
                if(m.messageLevel()==ConsoleMessage.MessageLevel.ERROR)
                    android.util.Log.e("Pitwall",m.sourceId()+":"+m.lineNumber()+" "+m.message());
                return true;
            }
        });
        bridge=new PitBridge(this);
        web.addJavascriptInterface(bridge,"Pit");
        web.setOnApplyWindowInsetsListener((v,i)->{
            int l=i.getSystemWindowInsetLeft(),t=i.getSystemWindowInsetTop(),r=i.getSystemWindowInsetRight(),b=i.getSystemWindowInsetBottom();
            if(Build.VERSION.SDK_INT>=30){
                Insets s=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                l=s.left;t=s.top;r=s.right;b=s.bottom;
            }
            if(Build.VERSION.SDK_INT>=28 && i.getDisplayCutout()!=null){
                DisplayCutout c=i.getDisplayCutout();
                l=Math.max(l,c.getSafeInsetLeft());t=Math.max(t,c.getSafeInsetTop());
                r=Math.max(r,c.getSafeInsetRight());b=Math.max(b,c.getSafeInsetBottom());
            }
            if(Build.VERSION.SDK_INT>=29){
                Insets g=i.getSystemGestureInsets();
                l=Math.max(l,g.left);r=Math.max(r,g.right);b=Math.max(b,g.bottom);t=Math.max(t,g.top);
            }
            if(Build.VERSION.SDK_INT>=31){
                for(int j=0;j<4;j++){
                    RoundedCorner c=i.getRoundedCorner(j); if(c==null)continue;
                    int margin=(c.getRadius()+2)/3;
                    if(j==0||j==3)l=Math.max(l,margin);else r=Math.max(r,margin);
                    if(j<2)t=Math.max(t,margin);else b=Math.max(b,margin);
                }
            }
            float d=getResources().getDisplayMetrics().density;
            padding=l/d+","+t/d+","+r/d+","+b/d;
            notifyInsets();
            return i;
        });
        setContentView(web);
        if(Build.VERSION.SDK_INT>=33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,this::back);
        bars(false);
        web.loadUrl(ORIGIN+"index.html");
    }
    void notifyInsets(){js("window.insets&&insets("+padding+")");}
    void js(String code){runOnUiThread(()->{if(!isDestroyed())web.evaluateJavascript(code,null);});}
    void notice(String text){js("window.note&&note("+JSONObject.quote(text)+")");}
    void bars(boolean full){
        immersive=full;
        if(Build.VERSION.SDK_INT>=30){
            WindowInsetsController c=getWindow().getInsetsController();
            if(c!=null){
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                if(full)c.hide(WindowInsets.Type.systemBars());else c.show(WindowInsets.Type.systemBars());
            }
        } else getWindow().getDecorView().setSystemUiVisibility(1792|(full?4102:0));
        web.requestApplyInsets();
    }
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus)bars(immersive);}
    @Override public void onStart(){super.onStart();web.onResume();bridge.start();}
    @Override public void onStop(){bridge.stop();web.onPause();super.onStop();}
    @Override public void onDestroy(){web.destroy();bridge.close();super.onDestroy();}
    @Override public void onBackPressed(){back();}
    void back(){web.evaluateJavascript("window.goBack&&goBack()",value->{if(!"true".equals(value))moveTaskToBack(true);});}
    @Override public void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("kind",kind);b.putInt("id",imageId);}

    void choose(String action,int id){
        kind=action;imageId=id;
        boolean export="export".equals(kind);
        Intent intent=new Intent(export?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType(export?"application/octet-stream":"image/*");
        if(export)intent.putExtra(Intent.EXTRA_TITLE,"pitwall-track-layouts.pitmaps");
        try{startActivityForResult(intent,7);}catch(ActivityNotFoundException e){notice("未找到系统文件选择器");}
    }
    @Override public void onActivityResult(int request,int code,Intent data){
        super.onActivityResult(request,code,data);
        if(request!=7||code!=RESULT_OK||data==null||data.getData()==null){notice("已取消");return;}
        final Uri uri=data.getData(); final String action=kind; final int id=imageId;
        bridge.worker.execute(()->{
            try{
                if("export".equals(action)){
                    Map<Integer,byte[]> layouts=bridge.maps.export();
                    try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){TrackLayoutPack.write(out,layouts);}
                    notice("已导出 "+layouts.size()+" 个布局的标定");return;
                }
                boolean car="car".equals(action),background="background".equals(action);
                BitmapFactory.Options opts=new BitmapFactory.Options();
                opts.inJustDecodeBounds=true;
                try(InputStream in=getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,opts);}
                if(opts.outWidth<16||opts.outHeight<16)throw new IOException();
                opts.inJustDecodeBounds=false;opts.inSampleSize=1;
                while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>(car?1024:background?2304:3072))opts.inSampleSize*=2;
                Bitmap bitmap;
                try(InputStream in=getContentResolver().openInputStream(uri)){bitmap=BitmapFactory.decodeStream(in,null,opts);}
                if(bitmap==null)throw new IOException();
                AtomicFile file=new AtomicFile(new File(getFilesDir(),(car?"car-top-":background?"background-":"aerial-")+id+".png"));
                FileOutputStream out=file.startWrite();
                try{if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException();file.finishWrite(out);}
                catch(Exception e){file.failWrite(out);throw e;}
                js(background?"backgroundReady("+id+")":"mediaReady("+car+","+id+")");
            }catch(Exception e){notice("读写失败，请检查文件和存储空间");}
        });
    }
}
