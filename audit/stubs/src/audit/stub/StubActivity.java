package audit.stub;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.widget.TextView;
import java.io.InputStream;

/** Stands in for an emulator, streaming or media app. Logs what the launcher sent as STUB_LAUNCH. */
public class StubActivity extends Activity {
    private static MediaSession session;

    @Override protected void onCreate(Bundle b) { super.onCreate(b); record(getIntent(), "create"); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); record(i, "newIntent"); }
    @Override protected void onStop() { super.onStop(); Log.i("STUB_LAUNCH", "stop pkg=" + getPackageName()); }

    private void record(Intent i, String how) {
        StringBuilder s = new StringBuilder();
        s.append("how=").append(how).append(" pkg=").append(getPackageName())
         .append(" cmp=").append(i.getComponent() == null ? null : i.getComponent().getClassName())
         .append(" action=").append(i.getAction()).append(" data=").append(i.getDataString())
         .append(" type=").append(i.getType()).append(" flags=0x").append(Integer.toHexString(i.getFlags()))
         .append(" display=").append(getWindowManager().getDefaultDisplay().getDisplayId());
        Uri uri = i.getData();
        Bundle x = i.getExtras();
        if (x != null) for (String k : x.keySet()) {
            Object v = x.get(k);
            s.append(" extra[").append(k).append("]=").append(v);
            if (v != null && !(v instanceof String)) s.append("(").append(v.getClass().getSimpleName()).append(")");
            if (uri == null && String.valueOf(v).startsWith("content://")) uri = Uri.parse(String.valueOf(v));
        }
        if (uri != null && "content".equals(uri.getScheme())) {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                s.append(" uriRead=").append(in.read(new byte[16]) > 0 ? "ok" : "empty");
            } catch (Exception e) { s.append(" uriRead=FAILED:").append(e.getClass().getSimpleName()); }
        }
        Log.i("STUB_LAUNCH", s.toString());
        TextView t = new TextView(this);
        t.setText("STUB APP\n" + s);
        t.setTextColor(Color.WHITE);
        t.setBackgroundColor(Color.rgb(20, 60, 30));
        t.setGravity(Gravity.CENTER);
        setContentView(t);
        if (getPackageName().contains("spotify")) startMedia();
    }

    private void startMedia() {
        if (session != null) return;
        session = new MediaSession(this, "stub");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { state(PlaybackState.STATE_PLAYING, "play"); }
            @Override public void onPause() { state(PlaybackState.STATE_PAUSED, "pause"); }
            @Override public void onSkipToNext() { Log.i("STUB_MEDIA", "next"); }
            @Override public void onSkipToPrevious() { Log.i("STUB_MEDIA", "previous"); }
            @Override public void onSeekTo(long p) { Log.i("STUB_MEDIA", "seek " + p); }
        });
        session.setMetadata(new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "Audit Test Track")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Synthetic Artist")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 240000).build());
        state(PlaybackState.STATE_PLAYING, "start");
        session.setActive(true);
    }

    private static void state(int st, String why) {
        Log.i("STUB_MEDIA", why);
        session.setPlaybackState(new PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO)
            .setState(st, 30000, 1f).build());
    }
}
