package com.fryenet.vpmusic;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.Locale;

public class MainActivity extends Activity {
    static final int BG=0xff131314,PANEL=0xff202022,RAISED=0xff2a2a2d,DIVIDER=0xff3b3b3f,MUTED=0xff94969e,BRIGHT=0xfff2f5f7,BLUE=0xff3b7df2,ACTIVE=0xff202f44;
    static final int PICK=41;
    PlaybackService service;
    boolean bound,showEq,seeking,updating;
    LinearLayout root,eq,empty;
    TextView title,details,elapsed,total,folder,count,status,emptyLabel,eqStatus,eqButton;
    ImageButton play,previous,next,reload;
    SeekBar seek,vol;
    CheckBox enabled;
    SeekBar[] sliders=new SeekBar[5];
    TextView[] dbLabels=new TextView[5];
    ListView list;
    SongAdapter adapter;
    int lastRevision=-1,lastIndex=-2,lastCount=-1;
    boolean lastPlaying;
    final Handler handler=new Handler(Looper.getMainLooper());
    final Runnable tick=new Runnable(){public void run(){refresh();handler.postDelayed(this,300);}};
    final ServiceConnection connection=new ServiceConnection(){
        public void onServiceConnected(ComponentName n,IBinder b){service=((PlaybackService.LocalBinder)b).get();lastRevision=-1;refresh();}
        public void onServiceDisconnected(ComponentName n){service=null;}
    };
    int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().setStatusBarColor(PANEL);getWindow().setNavigationBarColor(PANEL);
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        showEq=getPreferences(0).getBoolean("showEq",false);
        build();
        bound=bindService(new Intent(this,PlaybackService.class).setAction(PlaybackService.LOCAL),connection,BIND_AUTO_CREATE);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED&&!getPreferences(0).getBoolean("asked",false)){
            getPreferences(0).edit().putBoolean("asked",true).apply();requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},42);
        }
    }
    @Override public void onResume(){super.onResume();handler.removeCallbacks(tick);handler.post(tick);}
    @Override public void onPause(){handler.removeCallbacks(tick);super.onPause();}
    @Override public void onDestroy(){if(bound)unbindService(connection);super.onDestroy();}
    LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    GradientDrawable background(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    TextView label(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(size);t.setGravity(Gravity.CENTER_VERTICAL);t.setSingleLine();t.setEllipsize(TextUtils.TruncateAt.END);return t;}
    TextView mono(String s,int size,int color){TextView t=label(s,size,color);t.setTypeface(Typeface.MONOSPACE);return t;}
    void weight(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1));}
    void gap(LinearLayout l,int w){View v=new View(this);l.addView(v,new LinearLayout.LayoutParams(dp(w),1));}
    void divider(){View v=new View(this);v.setBackgroundColor(DIVIDER);root.addView(v,new LinearLayout.LayoutParams(-1,dp(1)));}
    TextView button(String s,int width,Runnable onClick){
        TextView v=label(s,13,BRIGHT);v.setGravity(Gravity.CENTER);v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);v.setBackground(background(RAISED,7));v.setPadding(dp(8),0,dp(8),0);v.setClickable(true);v.setFocusable(true);v.setOnClickListener(x->onClick.run());v.setLayoutParams(new LinearLayout.LayoutParams(width<0?-2:dp(width),dp(46)));return v;
    }
    ImageButton icon(int res,String desc,int width,int color,Runnable fn){
        ImageButton b=new ImageButton(this);b.setImageResource(res);b.setContentDescription(desc);b.setBackground(background(color,7));b.setPadding(dp(10),dp(10),dp(10),dp(10));b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);b.setLayoutParams(new LinearLayout.LayoutParams(dp(width),dp(46)));b.setOnClickListener(v->fn.run());return b;
    }
    SeekBar bar(int max){SeekBar b=new SeekBar(this);b.setMax(max);b.setProgressTintList(android.content.res.ColorStateList.valueOf(BLUE));b.setThumbTintList(android.content.res.ColorStateList.valueOf(BLUE));b.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(DIVIDER));b.setSplitTrack(false);return b;}
    void build(){
        root=column();root.setBackgroundColor(BG);setContentView(root);
        root.setOnApplyWindowInsetsListener((v,in)->{if(Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(bars.left,bars.top,bars.right,bars.bottom);}else v.setPadding(in.getSystemWindowInsetLeft(),in.getSystemWindowInsetTop(),in.getSystemWindowInsetRight(),in.getSystemWindowInsetBottom());return in;});
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        LinearLayout brand=row();brand.setPadding(dp(14),dp(8),dp(12),dp(8));brand.setBackgroundColor(PANEL);
        ImageView appIcon=new ImageView(this);appIcon.setImageResource(R.drawable.vpmusic_icon);brand.addView(appIcon,new LinearLayout.LayoutParams(dp(25),dp(25)));gap(brand,8);
        TextView name=label("VPMusic",19,BRIGHT);name.setTypeface(Typeface.DEFAULT,Typeface.BOLD);weight(brand,name);
        TextView more=button("⋮",42,this::menu);more.setTextSize(23);more.setContentDescription("More options");brand.addView(more,new LinearLayout.LayoutParams(dp(42),dp(40)));root.addView(brand);
        boolean wide=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout libraryPane=null;
        if(wide){
            LinearLayout split=row();split.setGravity(Gravity.TOP);root.addView(split,new LinearLayout.LayoutParams(-1,0,1));
            ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);split.addView(scroll,new LinearLayout.LayoutParams(0,-1,1.15f));
            LinearLayout left=column();left.setBackgroundColor(PANEL);scroll.addView(left,new ScrollView.LayoutParams(-1,-2));
            View separator=new View(this);separator.setBackgroundColor(DIVIDER);split.addView(separator,new LinearLayout.LayoutParams(dp(1),-1));
            libraryPane=column();split.addView(libraryPane,new LinearLayout.LayoutParams(0,-1,1));root=left;
        }
        LinearLayout controls=column();controls.setBackgroundColor(PANEL);controls.setPadding(dp(12),dp(4),dp(12),dp(10));root.addView(controls);
        LinearLayout toolbar=row();
        TextView open=button("Open Folder",-1,this::choose);open.setContentDescription("Open music folder");toolbar.addView(open,new LinearLayout.LayoutParams(0,dp(46),1.6f));gap(toolbar,6);
        previous=icon(R.drawable.ic_previous,"Previous song",46,RAISED,()->{if(service!=null)service.previous();refresh();});toolbar.addView(previous);gap(toolbar,6);
        play=icon(R.drawable.ic_play,"Play",54,BLUE,()->{if(service!=null)service.toggle();refresh();});toolbar.addView(play);gap(toolbar,6);
        next=icon(R.drawable.ic_next,"Next song",46,RAISED,()->{if(service!=null)service.next();refresh();});toolbar.addView(next);gap(toolbar,6);
        eqButton=button("EQ",46,()->{showEq=!showEq;getPreferences(0).edit().putBoolean("showEq",showEq).apply();updateEqVisible();});toolbar.addView(eqButton);controls.addView(toolbar);
        LinearLayout now=column();now.setPadding(dp(2),dp(12),dp(2),0);
        title=label("No song selected",16,BRIGHT);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);now.addView(title);
        details=label("",12,MUTED);now.addView(details);controls.addView(now);
        LinearLayout time=row();elapsed=mono("0:00",11,MUTED);time.addView(elapsed);seek=bar(1000);seek.setContentDescription("Playback position");time.addView(seek,new LinearLayout.LayoutParams(0,dp(36),1));total=mono("0:00",11,MUTED);time.addView(total);controls.addView(time);
        seek.setEnabled(false);seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int x,boolean user){if(user&&service!=null)elapsed.setText(clock(service.duration*x/1000));}
            public void onStartTrackingTouch(SeekBar b){seeking=true;}
            public void onStopTrackingTouch(SeekBar b){if(service!=null)service.seek((int)(service.duration*b.getProgress()/1000));seeking=false;}
        });
        LinearLayout sound=row();TextView volumeLabel=label("Volume",12,MUTED);sound.addView(volumeLabel);vol=bar(100);vol.setContentDescription("Player volume");sound.addView(vol,new LinearLayout.LayoutParams(0,dp(32),1));vol.setProgress(80);
        vol.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int p,boolean u){if(u&&service!=null)service.setVolume(p/100f);}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});controls.addView(sound);
        eq=column();eq.setPadding(dp(14),dp(8),dp(14),dp(10));eq.setBackgroundColor(PANEL);
        LinearLayout eqHead=row();TextView eqTitle=label("EQUALIZER",11,MUTED);eqTitle.setLetterSpacing(.10f);eqTitle.setTypeface(Typeface.DEFAULT,Typeface.BOLD);weight(eqHead,eqTitle);
        enabled=new CheckBox(this);enabled.setText("On");enabled.setTextSize(13);enabled.setChecked(true);enabled.setOnCheckedChangeListener((b,c)->{if(!updating&&service!=null){service.setEnabled(c);refresh();}});eqHead.addView(enabled);gap(eqHead,8);
        TextView flat=button("Flat",54,()->{if(service!=null){service.flat();refresh();}});flat.setTextColor(BLUE);eqHead.addView(flat,new LinearLayout.LayoutParams(dp(54),dp(40)));eq.addView(eqHead);
        LinearLayout bands=row();boolean landscape=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;int sliderHeight=landscape?76:116;String[] labels={"60","230","910","3.6k","14k"};
        LinearLayout scale=column();scale.setGravity(Gravity.CENTER);scale.addView(mono("+12",10,MUTED));View spring=new View(this);scale.addView(spring,new LinearLayout.LayoutParams(1,0,1));scale.addView(mono("−12",10,MUTED));bands.addView(scale,new LinearLayout.LayoutParams(dp(28),dp(sliderHeight)));
        for(int i=0;i<5;i++){
            final int bi=i;LinearLayout band=column();band.setGravity(Gravity.CENTER);dbLabels[i]=mono("0",11,MUTED);band.addView(dbLabels[i]);
            FrameLayout frame=new FrameLayout(this);SeekBar s=bar(24);sliders[i]=s;s.setProgress(12);s.setRotation(-90);s.setContentDescription(labels[i]+" Hz equalizer gain, minus 12 to plus 12 dB");
            FrameLayout.LayoutParams r=new FrameLayout.LayoutParams(dp(sliderHeight),dp(44),Gravity.CENTER);frame.addView(s,r);band.addView(frame,new LinearLayout.LayoutParams(dp(48),dp(sliderHeight)));
            TextView f=mono(labels[i],11,BRIGHT);band.addView(f);bands.addView(band,new LinearLayout.LayoutParams(0,-2,1));
            s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar bar,int v,boolean user){dbLabels[bi].setText(db(v-12));if(user&&service!=null)service.setGain(bi,v-12);}public void onStartTrackingTouch(SeekBar b){} public void onStopTrackingTouch(SeekBar b){}});
        }
        eq.addView(bands);
        eqStatus=label("",10,MUTED);eqStatus.setPadding(0,dp(5),0,0);eq.addView(eqStatus);root.addView(eq);updateEqVisible();
        if(libraryPane!=null)root=libraryPane;
        divider();LinearLayout header=row();header.setPadding(dp(14),0,dp(8),0);
        TextView songs=label("SONGS",11,MUTED);songs.setTypeface(Typeface.DEFAULT,Typeface.BOLD);songs.setLetterSpacing(.10f);header.addView(songs);gap(header,7);count=mono("0",11,MUTED);header.addView(count);gap(header,10);
        folder=label("No folder",11,MUTED);folder.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);weight(header,folder);gap(header,4);
        reload=new ImageButton(this);reload.setContentDescription("Refresh folder");reload.setImageResource(android.R.drawable.ic_popup_sync);reload.setColorFilter(MUTED);reload.setBackgroundColor(Color.TRANSPARENT);reload.setOnClickListener(v->{if(service!=null)service.refreshFolder();});header.addView(reload,new LinearLayout.LayoutParams(dp(40),dp(40)));root.addView(header);divider();
        FrameLayout body=new FrameLayout(this);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));list=new ListView(this);list.setDivider(null);list.setCacheColorHint(Color.TRANSPARENT);list.setSelector(android.R.color.transparent);list.setPadding(0,dp(4),0,dp(4));adapter=new SongAdapter();list.setAdapter(adapter);list.setOnItemClickListener((p,v,pos,id)->{if(service!=null)service.load(pos,true);refresh();});body.addView(list,new FrameLayout.LayoutParams(-1,-1));
        empty=column();empty.setGravity(Gravity.CENTER);ImageView music=new ImageView(this);music.setImageResource(R.drawable.ic_note);music.setColorFilter(MUTED);empty.addView(music,new LinearLayout.LayoutParams(dp(38),dp(38)));emptyLabel=label("Open a folder to play music",13,MUTED);emptyLabel.setGravity(Gravity.CENTER);emptyLabel.setPadding(dp(12),dp(12),dp(12),dp(8));empty.addView(emptyLabel,new LinearLayout.LayoutParams(-1,-2));TextView emptyOpen=button("Open Folder",128,this::choose);emptyOpen.setTextColor(BLUE);empty.addView(emptyOpen);body.addView(empty,new FrameLayout.LayoutParams(-1,-1));
        divider();LinearLayout footer=row();footer.setBackgroundColor(PANEL);footer.setPadding(dp(14),0,dp(14),0);status=mono("● READY",10,MUTED);weight(footer,status);footer.addView(mono("VPMusic",10,MUTED));root.addView(footer,new LinearLayout.LayoutParams(-1,dp(30)));
    }
    void menu(){String[] opts={"Include subfolders"+(service!=null&&service.recursive?"  ✓":""),"Refresh folder","About VPMusic"};new AlertDialog.Builder(this).setItems(opts,(d,i)->{if(i==0){if(service!=null)service.setRecursive(!service.recursive);}else if(i==1){if(service!=null)service.refreshFolder();}else new AlertDialog.Builder(this).setTitle("VPMusic 1.0").setMessage("Developed by Fryenet\nfryenet.com\n\nAndroid edition • local music and five-band EQ").setPositiveButton("OK",null).show();}).show();}
    void choose(){boolean initial=service!=null&&service.recursive;final boolean[] sub={initial};new AlertDialog.Builder(this).setTitle("Choose your music folder").setMultiChoiceItems(new String[]{"Include subfolders"},new boolean[]{initial},(d,i,b)->sub[i]=b).setNegativeButton("Cancel",null).setPositiveButton("Open Folder",(d,w)->{getPreferences(0).edit().putBoolean("pickSub",sub[0]).apply();Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);startActivityForResult(i,PICK);}).show();}
    @Override public void onActivityResult(int r,int c,Intent data){super.onActivityResult(r,c,data);if(r==PICK&&c==RESULT_OK&&data!=null&&data.getData()!=null){Uri uri=data.getData();try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);if(service!=null)service.selectFolder(uri,getPreferences(0).getBoolean("pickSub",false));else Toast.makeText(this,"Player starting. Please reopen folder.",Toast.LENGTH_SHORT).show();}catch(Exception ex){new AlertDialog.Builder(this).setMessage("Could not access this folder. Please choose another.").setPositiveButton("OK",null).show();}}}
    void updateEqVisible(){if(eq!=null)eq.setVisibility(showEq?View.VISIBLE:View.GONE);if(eqButton!=null)eqButton.setTextColor(showEq?BLUE:BRIGHT);}
    String clock(long ms){long v=Math.max(0,ms)/1000;return String.format(Locale.ROOT,"%d:%02d",v/60,v%60);}
    String db(int d){return d>0?"+"+d:d==0?"0":Integer.toString(d);}
    String lastError="";
    void refresh(){
        if(service==null)return;PlaybackService s=service;Track track=s.current();
        if(lastRevision!=s.revision){
            lastRevision=s.revision;updating=true;
            title.setText(track==null?"No song selected":track.title);details.setText(track==null?"":track.details());details.setVisibility(track!=null&&!track.details().isEmpty()?View.VISIBLE:View.GONE);
            play.setImageResource(s.playing||s.desiredPlay?R.drawable.ic_pause:R.drawable.ic_play);play.setContentDescription(s.playing||s.desiredPlay?"Pause":"Play");previous.setEnabled(!s.tracks.isEmpty());next.setEnabled(!s.tracks.isEmpty());play.setEnabled(!s.tracks.isEmpty());
            seek.setEnabled(s.ready&&s.duration>0);vol.setProgress(Math.round(s.volume*100));enabled.setChecked(s.enabled);
            for(int i=0;i<5;i++){sliders[i].setProgress(s.gains[i]+12);sliders[i].setEnabled(s.enabled);dbLabels[i].setText(db(s.gains[i]));}eqStatus.setText(s.eqStatus);
            count.setText(Integer.toString(s.tracks.size()));folder.setText(s.folderName+(s.recursive&&s.folder!=null?" (+ subfolders)":""));reload.setEnabled(s.folder!=null&&!s.loading);
            empty.setVisibility(s.tracks.isEmpty()?View.VISIBLE:View.GONE);list.setVisibility(s.tracks.isEmpty()?View.GONE:View.VISIBLE);
            emptyLabel.setText(s.loading?"Reading music folder…":s.folder==null?"Open a folder to play music":"No audio files found");
            status.setText(s.loading?"● READING FOLDER":s.playing?"● PLAYING":s.desiredPlay?"● LOADING":"● READY");status.setTextColor(s.playing?BLUE:MUTED);
            if(lastIndex!=s.index||lastCount!=s.tracks.size()||lastPlaying!=s.playing){adapter.notifyDataSetChanged();if(lastIndex!=s.index&&s.index>=0&&(s.index<list.getFirstVisiblePosition()||s.index>list.getLastVisiblePosition()))list.setSelection(s.index);lastIndex=s.index;lastCount=s.tracks.size();lastPlaying=s.playing;}else adapter.notifyDataSetChanged();
            if(!s.error.isEmpty()&&!s.error.equals(lastError)){lastError=s.error;Toast.makeText(this,s.error,Toast.LENGTH_LONG).show();}else if(s.error.isEmpty())lastError="";
            updating=false;
        }
        total.setText(clock(s.duration));if(!seeking){elapsed.setText(clock(s.position()));seek.setProgress(s.duration<=0?0:(int)(1000L*s.position()/s.duration));}
    }
    final class SongAdapter extends BaseAdapter {
        public int getCount(){return service==null?0:service.tracks.size();}
        public Object getItem(int i){return service.tracks.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int i,View recycled,android.view.ViewGroup parent){
            Track t=service.tracks.get(i);boolean active=i==service.index;
            LinearLayout r=row();r.setPadding(dp(12),dp(8),dp(12),dp(8));r.setMinimumHeight(dp(52));r.setBackgroundColor(active?ACTIVE:i%2==0?BG:0xff19191b);
            TextView num=mono(String.format(Locale.ROOT,"%02d",i+1),11,active?BLUE:MUTED);num.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);r.addView(num,new LinearLayout.LayoutParams(dp(32),-2));gap(r,10);
            ImageView ico=new ImageView(MainActivity.this);ico.setImageResource(active&&service.playing?R.drawable.ic_play:R.drawable.ic_note);ico.setColorFilter(active?BLUE:MUTED);r.addView(ico,new LinearLayout.LayoutParams(dp(18),dp(18)));gap(r,10);
            LinearLayout words=column();TextView name=label(t.title,14,BRIGHT);if(active)name.setTypeface(Typeface.DEFAULT,Typeface.BOLD);words.addView(name);if(!t.details().isEmpty())words.addView(label(t.details(),12,MUTED));weight(r,words);gap(r,8);r.addView(mono(t.type,10,MUTED));return r;
        }
    }
}
