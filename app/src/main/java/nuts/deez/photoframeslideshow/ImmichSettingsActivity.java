package nuts.deez.photoframeslideshow;

import android.os.Bundle;
import android.content.Context;
import android.graphics.Color;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.*;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

public class ImmichSettingsActivity extends AppCompatActivity {
    private ImmichConfig config;
    private LinearLayout form;
    private TextView status;
    private Spinner memoryMode;
    private final Map<String,EditText> fields=new HashMap<>();
    private final Map<String,Switch> switches=new HashMap<>();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final StatusBarGuard guard=new StatusBarGuard();
    @Override protected void attachBaseContext(Context base){super.attachBaseContext(AppLanguage.wrap(base));}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);config=ImmichConfig.load(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(getSupportActionBar()!=null)getSupportActionBar().hide();
        form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(32,24,32,40);form.setBackgroundColor(0xff10151c);
        ScrollView scroll=new ScrollView(this);scroll.addView(form);setContentView(scroll);
        label(R.string.immich_title);label(R.string.immich_direct_hint);
        field("server",R.string.immich_server,config.server,false,false);
        field("key",R.string.immich_key,config.key,true,false);
        status=label(R.string.immich_permissions);
        button(R.string.immich_test,()->{
            try{
                final ImmichConfig c=read();status.setText(R.string.immich_connecting);
                worker.execute(()->{try{JSONObjectVersion(new ImmichApi(c));}catch(Exception e){report(e);}});
            }catch(Exception e){report(e);}
        });
        field("albums",R.string.immich_albums,config.albums,false,false);picker("albums","albums",R.string.immich_choose_albums);
        field("excluded",R.string.immich_excluded,config.excluded,false,false);picker("albums","excluded",R.string.immich_choose_excluded);
        field("people",R.string.immich_people,config.people,false,false);picker("people","people",R.string.immich_choose_people);
        field("tags",R.string.immich_tags,config.tags,false,false);picker("tags","tags",R.string.immich_choose_tags);
        toggle("favorites",R.string.immich_favorites,config.favorites);
        label(R.string.immich_memory_mode);
        memoryMode=new Spinner(this);
        ArrayAdapter<String> modes=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,new String[]{getString(R.string.immich_memory_off),getString(R.string.immich_memory_mix),getString(R.string.immich_memory_only)}) {
            private android.view.View style(android.view.View view){TextView text=(TextView)view;text.setTextColor(0xfff3f6fa);text.setTextSize(16);text.setPadding(16,20,16,20);text.setBackgroundColor(0xff243241);return view;}
            @Override public android.view.View getView(int position,android.view.View reuse,android.view.ViewGroup parent){return style(super.getView(position,reuse,parent));}
            @Override public android.view.View getDropDownView(int position,android.view.View reuse,android.view.ViewGroup parent){return style(super.getDropDownView(position,reuse,parent));}
        };
        modes.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);memoryMode.setAdapter(modes);
        memoryMode.setSelection("only".equals(config.memoryMode)?2:"mixed".equals(config.memoryMode)?1:0);form.addView(memoryMode);
        memoryMode.setTag("memoryMode");
        field("memoryDays",R.string.immich_memory_days,String.valueOf(config.memoryDays),false,true);
        field("memoryInterval",R.string.immich_memory_interval,String.valueOf(config.memoryInterval),false,true);
        label(R.string.immich_memory_hint);
        field("since",R.string.immich_since,config.since,false,false);field("until",R.string.immich_until,config.until,false,false);
        field("rating",R.string.immich_rating,String.valueOf(config.rating),false,true);
        label(R.string.immich_fixed_cache);
        field("syncMinutes",R.string.immich_refresh,String.valueOf(config.syncMinutes),false,true);
        toggle("offlineOnly",R.string.immich_offline_only,config.offlineOnly);
        label(R.string.immich_cache_hint);
        TextView cacheStatus=label(R.string.immich_cache_loading);
        worker.execute(()->{try{String summary=new ImmichLibrary(this,config).cacheSummary();runOnUiThread(()->{if(!isDestroyed())cacheStatus.setText(summary);});}catch(Exception e){runOnUiThread(()->{if(!isDestroyed())cacheStatus.setText(R.string.immich_cache_unavailable);});}});
        button(R.string.immich_save,()->save(false));button(R.string.immich_download_all,()->save(true));
        button(R.string.text_back_to_frame,this::finish);
    }
    private void JSONObjectVersion(ImmichApi api)throws Exception {
        org.json.JSONObject version=new org.json.JSONObject(api.json("/server/version",null));
        int count=api.search(null).getJSONArray("items").length();
        String message=getString(R.string.immich_connected,version.optInt("major")+"."+version.optInt("minor")+"."+version.optInt("patch"),count);
        runOnUiThread(()->{if(!isDestroyed())status.setText(message);});
    }
    private TextView label(int id){TextView v=new TextView(this);v.setText(id);v.setTextSize(16);v.setTextColor(0xffe2eaf2);v.setPadding(0,18,0,8);form.addView(v);return v;}
    private void field(String key,int title,String value,boolean secret,boolean number){
        label(title);EditText v=new EditText(this);v.setSingleLine(true);v.setTextColor(Color.WHITE);v.setText(value);
        v.setInputType(number?InputType.TYPE_CLASS_NUMBER:InputType.TYPE_CLASS_TEXT|(secret?InputType.TYPE_TEXT_VARIATION_PASSWORD:InputType.TYPE_TEXT_VARIATION_NORMAL));
        v.setSaveEnabled(!secret);if(secret&&android.os.Build.VERSION.SDK_INT>=26)v.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        form.addView(v);fields.put(key,v);
    }
    private void toggle(String key,int title,boolean checked){Switch v=new Switch(this);v.setText(title);v.setTextColor(Color.WHITE);v.setChecked(checked);v.setPadding(0,16,0,16);form.addView(v);switches.put(key,v);}
    private void button(int title,Runnable action){Button v=new Button(this);v.setText(title);v.setAllCaps(false);v.setOnClickListener(w->action.run());form.addView(v);}
    private String value(String key){return fields.get(key).getText().toString().trim();}
    private int number(String key,int min,int max){int n=Integer.parseInt(value(key));if(n<min||n>max)throw new IllegalArgumentException(getString(R.string.immich_number_range,key,min,max));return n;}
    private ImmichConfig read()throws Exception{
        ImmichConfig c=ImmichConfig.load(this);c.server=value("server");c.key=value("key");c.base();
        c.albums=value("albums");c.excluded=value("excluded");c.people=value("people");c.tags=value("tags");
        for(String key:new String[]{"albums","excluded","people","tags"})for(String id:value(key).split(","))if(!id.trim().isEmpty()&&!id.trim().matches("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}"))throw new IllegalArgumentException(getString(R.string.immich_invalid_id));
        c.since=value("since");c.until=value("until");
        SimpleDateFormat fmt=new SimpleDateFormat("yyyy-MM-dd",Locale.US);fmt.setLenient(false);
        for(String date:new String[]{c.since,c.until})if(!date.isEmpty()){if(!date.matches("\\d{4}-\\d{2}-\\d{2}"))throw new IllegalArgumentException("yyyy-MM-dd");fmt.parse(date);}
        if(!c.since.isEmpty()&&!c.until.isEmpty()&&c.since.compareTo(c.until)>0)throw new IllegalArgumentException(getString(R.string.immich_invalid_dates));
        c.favorites=switches.get("favorites").isChecked();
        c.memoryMode=new String[]{"off","mixed","only"}[memoryMode.getSelectedItemPosition()];c.memories="only".equals(c.memoryMode);
        c.memoryDays=number("memoryDays",0,30);c.memoryInterval=number("memoryInterval",1,50);
        c.offlineOnly=switches.get("offlineOnly").isChecked();
        c.rating=number("rating",0,5);c.syncMinutes=number("syncMinutes",5,1440);return c;
    }
    private void save(boolean all){try{ImmichConfig c=read();if(all&&c.offlineOnly){status.setText(R.string.immich_disable_offline_to_download);return;}c.save(this);ImmichConfig.prefs(this).edit().putBoolean("downloadAll",all).apply();finish();}catch(Exception e){report(e);}}
    private void report(Exception e){runOnUiThread(()->{if(!isDestroyed())status.setText(e.getMessage()==null?getString(R.string.immich_failed):e.getMessage());});}
    private void picker(String kind,String key,int title){button(title,()->{
        try{ImmichConfig c=read();status.setText(R.string.immich_connecting);worker.execute(()->{
            try{
                List<String[]> options=new ImmichApi(c).options(kind);
                runOnUiThread(()->{if(isDestroyed())return;Set<String> selected=new LinkedHashSet<>(Arrays.asList(value(key).split(",")));
                    String[] labels=new String[options.size()];boolean[] checked=new boolean[options.size()];
                    for(int i=0;i<options.size();i++){labels[i]=options.get(i)[1];checked[i]=selected.contains(options.get(i)[0]);}
                    status.setText(R.string.immich_permissions);
                    new AlertDialog.Builder(this).setTitle(title).setMultiChoiceItems(labels,checked,(dialog,i,yes)->{if(yes)selected.add(options.get(i)[0]);else selected.remove(options.get(i)[0]);})
                        .setPositiveButton(android.R.string.ok,(dialog,which)->{selected.remove("");StringBuilder text=new StringBuilder();for(String id:selected){if(text.length()>0)text.append(',');text.append(id);}fields.get(key).setText(text);})
                        .setNegativeButton(android.R.string.cancel,null).show();
                });
            }catch(Exception e){report(e);}
        });}catch(Exception e){report(e);}
    });}
    @Override protected void onResume(){super.onResume();guard.start(this);}
    @Override protected void onPause(){guard.stop();super.onPause();}
    @Override protected void onDestroy(){worker.shutdownNow();guard.stop();super.onDestroy();}
}
