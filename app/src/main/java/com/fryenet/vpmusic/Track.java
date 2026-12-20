package com.fryenet.vpmusic;

import android.content.Context;
import android.media.MediaDescription;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import java.util.Locale;

final class Track {
    final Uri uri;
    final String filename, title, artist, album, type;
    Track(Context c, Uri u, String name) {
        uri=u; filename=name;
        String t=null,a=null,b=null;
        MediaMetadataRetriever retriever=new MediaMetadataRetriever();
        try {
            retriever.setDataSource(c,u);
            t=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
            a=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
            b=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM);
        } catch(Exception ignored) {} finally {try {retriever.release();}catch(Exception ignored){}}
        title=clean(t).isEmpty()?name:clean(t); artist=clean(a); album=clean(b);
        int dot=name.lastIndexOf('.');
        type=dot<0?"AUDIO":name.substring(dot+1).toUpperCase(Locale.ROOT);
    }
    static String clean(String s){return s==null?"":s.trim();}
    String details(){return artist+(artist.isEmpty()||album.isEmpty()?"":" • ")+album;}
    MediaDescription description() {return new MediaDescription.Builder().setMediaId(uri.toString()).setTitle(title).setSubtitle(details()).setDescription(type).build();}
}
