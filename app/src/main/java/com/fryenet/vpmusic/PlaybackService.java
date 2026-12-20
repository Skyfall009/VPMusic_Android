package com.fryenet.vpmusic;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.media.*;
import android.media.audiofx.*;
import android.media.browse.MediaBrowser;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.service.media.MediaBrowserService;
import java.util.*;
import java.util.concurrent.*;
import java.security.MessageDigest;

public class PlaybackService extends MediaBrowserService {
    static final String LOCAL="com.fryenet.vpmusic.LOCAL", CHANNEL="playback", ROOT="library";
    static final int[] FREQ={60,230,910,3600,14000};
    final ArrayList<Track> tracks=new ArrayList<>();
    final int[] gains=new int[5];
    final Handler main=new Handler(Looper.getMainLooper());
    final ExecutorService scanner=Executors.newSingleThreadExecutor();
    final Binder local=new LocalBinder();
    final String nonce=UUID.randomUUID().toString();
    SharedPreferences prefs;
    MediaSession session;
    MediaPlayer player;
    AudioManager audio;
    AudioFocusRequest focus;
    DynamicsProcessing dynamics;
    Equalizer equalizer;
    Uri folder;
    String folderName="No folder", error="", eqStatus="EQ ready when a track loads";
    boolean recursive, enabled=true, playing, ready, loading, resumeOnFocus, desiredPlay, foreground, focused, notified;
    float volume=.8f, duck=1f;
    int index=-1, revision=0, scanGeneration=0, playerGeneration=0;
    int seekPending=-1;
    long duration=0;
    final AudioAttributes attrs=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    public class LocalBinder extends Binder { PlaybackService get(){return PlaybackService.this;} }
    final BroadcastReceiver noisy=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){pause(true);}};
    @Override public void onCreate(){
        super.onCreate();
        prefs=getSharedPreferences("vpmusic",MODE_PRIVATE);
        volume=prefs.getFloat("volume",.8f); enabled=prefs.getBoolean("eq",true); recursive=prefs.getBoolean("recursive",false);
        for(int i=0;i<5;i++)gains[i]=prefs.getInt("gain"+i,0);
        audio=(AudioManager)getSystemService(AUDIO_SERVICE);
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attrs).setOnAudioFocusChangeListener(this::focusChange,main).setWillPauseWhenDucked(false).build();
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"VPMusic playback",NotificationManager.IMPORTANCE_LOW));
        session=new MediaSession(this,"VPMusic");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS|MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setSessionActivity(activityIntent());
        session.setCallback(new MediaSession.Callback(){
            @Override public void onPlay(){play();}
            @Override public void onPause(){pause(true);}
            @Override public void onStop(){pause(true);seek(0);stopForeground(true);foreground=false;notified=false;getSystemService(NotificationManager.class).cancel(1);stopSelf();}
            @Override public void onSkipToNext(){next();}
            @Override public void onSkipToPrevious(){previous();}
            @Override public void onSeekTo(long p){seek((int)Math.min(Integer.MAX_VALUE,p));}
            @Override public void onPlayFromMediaId(String id,Bundle e){for(int i=0;i<tracks.size();i++)if(tracks.get(i).uri.toString().equals(id)){load(i,true);return;}}
            @Override public void onPlayFromSearch(String q,Bundle e){if(q==null||q.trim().isEmpty()){play();return;}String needle=q.toLowerCase(Locale.ROOT); for(int i=0;i<tracks.size();i++){Track t=tracks.get(i);if((t.title+" "+t.details()).toLowerCase(Locale.ROOT).contains(needle)){load(i,true);return;}}error="No matching song";publish();}
            @Override public void onSkipToQueueItem(long id){if(id>=0&&id<tracks.size())load((int)id,true);}
        });
        session.setActive(true);setSessionToken(session.getSessionToken());
        IntentFilter f=new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(noisy,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(noisy,f);
        String saved=prefs.getString("folder","");
        if(!saved.isEmpty()){folder=Uri.parse(saved);folderName=prefs.getString("folderName","Music");scan(folder,recursive,false);}
        publish();
    }
    @Override public IBinder onBind(Intent i){if(LOCAL.equals(i.getAction()))return local;return super.onBind(i);}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null&&nonce.equals(i.getStringExtra("nonce"))){
            String a=i.getAction();if("toggle".equals(a))toggle();else if("next".equals(a))next();else if("previous".equals(a))previous();else if("stop".equals(a)){pause(true);stopForeground(true);foreground=false;notified=false;getSystemService(NotificationManager.class).cancel(1);stopSelf();}
        }
        return START_NOT_STICKY;
    }
    boolean allowed(String pkg,int uid){
        if(uid==android.os.Process.myUid()||uid==android.os.Process.SYSTEM_UID)return true;
        if(!Arrays.asList("com.google.android.projection.gearhead","com.google.android.googlequicksearchbox","com.android.bluetooth","com.google.android.bluetooth","com.android.systemui").contains(pkg))return false;
        try{
            PackageManager pm=getPackageManager(); ApplicationInfo info=pm.getApplicationInfo(pkg,0);
            if(info.uid!=uid)return false;
            if((info.flags&(ApplicationInfo.FLAG_SYSTEM|ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0)return true;
            PackageInfo p=pm.getPackageInfo(pkg,PackageManager.GET_SIGNING_CERTIFICATES);
            for(Signature s:p.signingInfo.getSigningCertificateHistory()){
                byte[] hash=MessageDigest.getInstance("SHA-1").digest(s.toByteArray());
                StringBuilder h=new StringBuilder();for(byte b:hash)h.append(String.format(Locale.ROOT,"%02x",b&255));
                if(h.toString().equals("38918a453d07199354f8b19af05ec6562ced5788"))return true;
            }
        }catch(Exception ignored){}
        return false;
    }
    @Override public BrowserRoot onGetRoot(String pkg,int uid,Bundle hints){return allowed(pkg,uid)?new BrowserRoot(ROOT,null):null;}
    @Override public void onLoadChildren(String id,Result<List<MediaBrowser.MediaItem>> result){
        ArrayList<MediaBrowser.MediaItem> out=new ArrayList<>();
        if(ROOT.equals(id)){
            // Paginate large libraries using browsable groups, avoiding Binder transaction limits.
            if(tracks.size()>200){for(int i=0;i<tracks.size();i+=200){MediaDescription d=new MediaDescription.Builder().setMediaId("group:"+i).setTitle("Songs "+(i+1)+"–"+Math.min(i+200,tracks.size())).build();out.add(new MediaBrowser.MediaItem(d,MediaBrowser.MediaItem.FLAG_BROWSABLE));}}
            else for(Track t:tracks)out.add(new MediaBrowser.MediaItem(t.description(),MediaBrowser.MediaItem.FLAG_PLAYABLE));
        }else if(id.startsWith("group:")){try {int from=Integer.parseInt(id.substring(6));for(int i=Math.max(0,from);i<Math.min(from+200,tracks.size());i++)out.add(new MediaBrowser.MediaItem(tracks.get(i).description(),MediaBrowser.MediaItem.FLAG_PLAYABLE));}catch(Exception ignored){}}
        result.sendResult(out);
    }
    void selectFolder(Uri u,boolean sub){folder=u;recursive=sub;folderName=nameOf(u);prefs.edit().putString("folder",u.toString()).putString("folderName",folderName).putBoolean("recursive",sub).apply();scan(u,sub,false);}
    void refreshFolder(){if(folder!=null)scan(folder,recursive,true);}
    void setRecursive(boolean sub){recursive=sub;prefs.edit().putBoolean("recursive",sub).apply();refreshFolder();}
    String nameOf(Uri u){try{String id=DocumentsContract.getTreeDocumentId(u);Uri doc=DocumentsContract.buildDocumentUriUsingTree(u,id);try(Cursor c=getContentResolver().query(doc,new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())return c.getString(0);}}catch(Exception ignored){}return "Music";}
    void scan(Uri u,boolean sub,boolean keep){
        int generation=++scanGeneration;String prior=keep&&current()!=null?current().uri.toString():prefs.getString("lastTrack","");
        loading=true;error="";revision++;
        scanner.execute(()->{
            ArrayList<Track> found=new ArrayList<>();String failure=null;
            try{walk(u,DocumentsContract.getTreeDocumentId(u),sub,new HashSet<>(),found);found.sort((a,b)->natural(a.filename,b.filename));}
            catch(Exception e){failure="Couldn't read music folder. Open Folder to grant access again.";}
            String message=failure;
            main.post(()->{
                if(generation!=scanGeneration)return;
                loading=false;
                if(message!=null){error=message;revision++;publish();return;}
                boolean wasPlaying=keep&&playing;int oldPosition=keep?position():0;
                boolean same=keep&&current()!=null&&current().uri.toString().equals(prior);
                releasePlayer();abandon();tracks.clear();tracks.addAll(found);index=-1;duration=0;
                if(!tracks.isEmpty()){int pick=0;for(int j=0;j<tracks.size();j++)if(tracks.get(j).uri.toString().equals(prior)){pick=j;break;}
                    load(pick,wasPlaying);if(same&&current()!=null&&current().uri.toString().equals(prior))seek(oldPosition);
                }else{playing=false;stopForeground(true);foreground=false;notified=false;getSystemService(NotificationManager.class).cancel(1);publish();}
                notifyChildrenChanged(ROOT);revision++;
            });
        });
    }
    static int natural(String a,String b){
        int i=0,j=0;while(i<a.length()&&j<b.length()){
            char x=Character.toLowerCase(a.charAt(i)),y=Character.toLowerCase(b.charAt(j));
            if(Character.isDigit(x)&&Character.isDigit(y)){int end=i,fin=j;while(end<a.length()&&Character.isDigit(a.charAt(end)))end++;while(fin<b.length()&&Character.isDigit(b.charAt(fin)))fin++;String n=a.substring(i,end).replaceFirst("^0+(?!$)",""),m=b.substring(j,fin).replaceFirst("^0+(?!$)","");int c=Integer.compare(n.length(),m.length());if(c==0)c=n.compareTo(m);if(c!=0)return c;i=end;j=fin;}else{if(x!=y)return Character.compare(x,y);i++;j++;}
        }return Integer.compare(a.length()-i,b.length()-j);
    }
    void walk(Uri tree,String id,boolean sub,Set<String> visited,List<Track> result)throws Exception{
        if(!visited.add(id))return;
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
        String[] cols={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE};
        ArrayList<String> dirs=new ArrayList<>();
        try(Cursor c=getContentResolver().query(children,cols,null,null,null)){
            if(c==null)throw new IllegalStateException("No document cursor");
            while(c.moveToNext()){
                String child=c.getString(0),name=c.getString(1),mime=c.getString(2);
                if(name==null||name.startsWith("."))continue;
                if(DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)){if(sub)dirs.add(child);}
                else if((mime!=null&&mime.startsWith("audio/"))||name.toLowerCase(Locale.ROOT).matches(".*\\.(mp3|wav|wave|m4a|aac|flac|ogg|opus|aif|aiff|caf|wma|amr|3gp|mp4)$")){
                    result.add(new Track(this,DocumentsContract.buildDocumentUriUsingTree(tree,child),name));
                }
            }
        }
        for(String dir:dirs)walk(tree,dir,true,visited,result);
    }
    Track current(){return index>=0&&index<tracks.size()?tracks.get(index):null;}
    int position(){try{return player!=null&&ready?player.getCurrentPosition():Math.max(0,seekPending);}catch(Exception ignored){return 0;}}
    void load(int i,boolean auto){
        if(i<0||i>=tracks.size())return;
        releasePlayer();index=i;duration=0;seekPending=-1;desiredPlay=auto;error="";
        Track t=current();prefs.edit().putString("lastTrack",t.uri.toString()).apply();
        int generation=++playerGeneration;revision++;
        try{
            MediaPlayer p=new MediaPlayer();player=p;p.setAudioAttributes(attrs);p.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);
            p.setDataSource(this,t.uri);p.setVolume(volume*duck,volume*duck);
            p.setOnPreparedListener(mp->{if(generation!=playerGeneration)return;ready=true;duration=mp.getDuration();attachEQ();if(seekPending>=0){int target=seekPending;seekPending=-1;seek(target);}if(desiredPlay)startPlayback();else{abandon();if(foreground){stopForeground(false);foreground=false;}publish();}});
            p.setOnCompletionListener(mp->{if(generation==playerGeneration)next();});
            p.setOnErrorListener((mp,w,e)->{if(generation==playerGeneration)fail("Can't play "+t.filename+" (unsupported or unreadable audio)");return true;});
            p.prepareAsync();publish();
        }catch(Exception e){fail("Can't play "+t.filename);}
    }
    void fail(String message){releasePlayer();abandon();error=message;duration=0;stopForeground(true);foreground=false;notified=false;getSystemService(NotificationManager.class).cancel(1);publish();}
    void play(){if(tracks.isEmpty())return;if(player==null){load(index<0?0:index,true);return;}desiredPlay=true;if(ready)startPlayback();else publish();}
    void startPlayback(){
        if(!ready||player==null)return;
        try{
            startService(new Intent(this,PlaybackService.class));
            startForeground(1,notification(true));foreground=true;notified=true;
            if(!focused){focused=audio.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;}
            if(!focused){error="Audio focus unavailable";desiredPlay=false;stopForeground(false);foreground=false;publish();return;}
            if(duration>0&&position()>=duration)player.seekTo(0);
            player.start();playing=true;error="";publish();
        }catch(Exception e){fail("Playback could not start: "+e.getClass().getSimpleName());}
    }
    void pause(boolean permanent){desiredPlay=false;if(permanent)resumeOnFocus=false;try{if(player!=null&&ready&&playing)player.pause();}catch(Exception ignored){}playing=false;if(permanent)abandon();if(foreground){stopForeground(false);foreground=false;}publish();}
    void abandon(){if(focused){audio.abandonAudioFocusRequest(focus);focused=false;}duck=1;}
    void focusChange(int f){if(f==AudioManager.AUDIOFOCUS_LOSS){pause(true);}else if(f==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT){resumeOnFocus=playing;pause(false);}else if(f==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK){duck=.22f;applyVolume();}else if(f==AudioManager.AUDIOFOCUS_GAIN){duck=1;applyVolume();if(resumeOnFocus){resumeOnFocus=false;play();}}}
    void toggle(){if(playing||desiredPlay)pause(true);else play();}
    void next(){if(!tracks.isEmpty())load((index+1)%tracks.size(),true);}
    void previous(){if(tracks.isEmpty())return;if(position()>3000){seek(0);return;}load((index-1+tracks.size())%tracks.size(),true);}
    void seek(int pos){if(player==null)return;if(!ready){seekPending=Math.max(0,pos);return;}try{player.seekTo(Math.max(0,Math.min(pos,(int)duration)),MediaPlayer.SEEK_CLOSEST);publish();}catch(Exception ignored){}}
    void setVolume(float f){volume=Math.max(0,Math.min(1,f));prefs.edit().putFloat("volume",volume).apply();applyVolume();}
    void applyVolume(){if(player!=null)try{player.setVolume(volume*duck,volume*duck);}catch(Exception ignored){}}
    void setGain(int i,int value){gains[i]=Math.max(-12,Math.min(12,value));prefs.edit().putInt("gain"+i,gains[i]).apply();applyEQ();}
    void setEnabled(boolean b){enabled=b;prefs.edit().putBoolean("eq",b).apply();applyEQ();}
    void flat(){for(int i=0;i<5;i++){gains[i]=0;prefs.edit().putInt("gain"+i,0).apply();}applyEQ();}
    void attachEQ(){
        releaseEQ();
        try{
            DynamicsProcessing.Config config=new DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,2,true,5,false,0,false,0,false).build();
            dynamics=new DynamicsProcessing(0,player.getAudioSessionId(),config);
            for(int i=0;i<5;i++){DynamicsProcessing.EqBand b=dynamics.getPreEqBandByChannelIndex(0,i);b.setCutoffFrequency(FREQ[i]);b.setGain(gains[i]);dynamics.setPreEqBandAllChannelsTo(i,b);}
            eqStatus="Five-band audio processing";applyEQ();if(dynamics!=null)return;
        }catch(Exception e){releaseEQ();}
        try{equalizer=new Equalizer(0,player.getAudioSessionId());eqStatus="Device EQ • mapped frequencies";applyEQ();}catch(Exception e){releaseEQ();eqStatus="EQ unavailable for this audio session";}
    }
    float mappedGain(float hz){if(hz<=FREQ[0])return gains[0];for(int i=1;i<5;i++){if(hz<=FREQ[i]){double t=Math.log(hz/FREQ[i-1])/Math.log((double)FREQ[i]/FREQ[i-1]);return (float)(gains[i-1]+t*(gains[i]-gains[i-1]));}}return gains[4];}
    void applyEQ(){try{if(dynamics!=null){for(int i=0;i<5;i++){DynamicsProcessing.EqBand b=dynamics.getPreEqBandByChannelIndex(0,i);b.setGain(gains[i]);dynamics.setPreEqBandAllChannelsTo(i,b);}if(dynamics.setEnabled(enabled)!=AudioEffect.SUCCESS)throw new IllegalStateException("Dynamics processing unavailable");}
        if(equalizer!=null){short[] range=equalizer.getBandLevelRange();for(short i=0;i<equalizer.getNumberOfBands();i++){int mb=Math.round(mappedGain(equalizer.getCenterFreq(i)/1000f)*100);equalizer.setBandLevel(i,(short)Math.max(range[0],Math.min(range[1],mb)));}if(equalizer.setEnabled(enabled)!=AudioEffect.SUCCESS)throw new IllegalStateException("Equalizer unavailable");}}
        catch(Exception e){eqStatus="EQ unavailable for this audio session";releaseEQ();}
    }
    void releaseEQ(){if(dynamics!=null){try{dynamics.release();}catch(Exception ignored){}dynamics=null;}if(equalizer!=null){try{equalizer.release();}catch(Exception ignored){}equalizer=null;}}
    void releasePlayer(){playerGeneration++;releaseEQ();if(player!=null){try{player.release();}catch(Exception ignored){}player=null;}ready=false;playing=false;desiredPlay=false;seekPending=-1;}
    PendingIntent activityIntent(){return PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
    PendingIntent action(String s,int id){return PendingIntent.getService(this,id,new Intent(this,PlaybackService.class).setAction(s).putExtra("nonce",nonce),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
    Notification notification(boolean active){
        Track t=current();Notification.Builder b=new Notification.Builder(this,CHANNEL).setContentTitle(t==null?"VPMusic":t.title).setContentText(t==null?"Choose a music folder":t.details()).setSmallIcon(R.drawable.ic_note).setContentIntent(activityIntent()).setVisibility(Notification.VISIBILITY_PUBLIC).setOnlyAlertOnce(true).setOngoing(active)
        .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1,2));
        b.addAction(new Notification.Action.Builder(R.drawable.ic_previous,"Previous",action("previous",1)).build());b.addAction(new Notification.Action.Builder(active?R.drawable.ic_pause:R.drawable.ic_play,active?"Pause":"Play",action("toggle",2)).build());b.addAction(new Notification.Action.Builder(R.drawable.ic_next,"Next",action("next",3)).build());
        b.setDeleteIntent(action("stop",4));return b.build();
    }
    void publish(){
        Track t=current();long actions=PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_STOP|PlaybackState.ACTION_SKIP_TO_NEXT|PlaybackState.ACTION_SKIP_TO_PREVIOUS|PlaybackState.ACTION_SEEK_TO|PlaybackState.ACTION_PLAY_FROM_MEDIA_ID|PlaybackState.ACTION_PLAY_FROM_SEARCH|PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM;
        int state=playing?PlaybackState.STATE_PLAYING:(desiredPlay&&!ready?PlaybackState.STATE_BUFFERING:(t==null?PlaybackState.STATE_NONE:PlaybackState.STATE_PAUSED));
        PlaybackState.Builder s=new PlaybackState.Builder().setActions(actions).setState(state,position(),playing?1:0,SystemClock.elapsedRealtime());
        if(index>=0)s.setActiveQueueItemId(index);if(!error.isEmpty())s.setErrorMessage(error);
        session.setPlaybackState(s.build());
        if(t!=null){session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_MEDIA_ID,t.uri.toString()).putString(MediaMetadata.METADATA_KEY_TITLE,t.title).putString(MediaMetadata.METADATA_KEY_ARTIST,t.artist).putString(MediaMetadata.METADATA_KEY_ALBUM,t.album).putLong(MediaMetadata.METADATA_KEY_DURATION,duration).build());
            ArrayList<MediaSession.QueueItem> queue=new ArrayList<>();int from=Math.max(0,index-50);for(int i=from;i<Math.min(tracks.size(),from+100);i++)queue.add(new MediaSession.QueueItem(tracks.get(i).description(),i));session.setQueue(queue);session.setQueueTitle(folderName);
            if(foreground||playing||notified) getSystemService(NotificationManager.class).notify(1,notification(playing));
        }else{session.setMetadata(null);session.setQueue(null);}
        revision++;
    }
    @Override public void onDestroy(){scanGeneration++;scanner.shutdownNow();main.removeCallbacksAndMessages(null);releasePlayer();abandon();try{unregisterReceiver(noisy);}catch(Exception ignored){}session.release();stopForeground(true);super.onDestroy();}
}
