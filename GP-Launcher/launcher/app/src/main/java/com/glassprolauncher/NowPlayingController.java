package com.glassprolauncher;

import android.animation.ValueAnimator;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Manages the Now Playing top-bar pill and media session tracking for HomeActivity:
 * listens to active MediaSessions, formats title/artist, animates the pill's text width,
 * handles media skip keys, and launches the active player app.
 */
final class NowPlayingController {

    interface Host {
        void showMediaPill(boolean show);
        void updateIsland(String title, CharSequence artist, Bitmap art, boolean playing);
        void updateHintBar();
        boolean isCompactFolded();
        void notice(CharSequence text);
        void launch(Intent intent);
    }

    /** " (feat. X)", " [with Y]" and the like: dropped so the title and artist fit the pill. */
    private static final Pattern FEATURING =
            Pattern.compile("\\s*[(\\[](feat\\.?|ft\\.?|featuring|with)\\s[^)\\]]*[)\\]]", Pattern.CASE_INSENSITIVE);
    static final String SEPARATOR = " · ";
    /** Paused or stopped this long, Now Playing goes; playing again brings it back. */
    private static final long MEDIA_LINGER_MS = 60_000;

    private final Context context;
    private final Handler main;
    private final MediaSessionManager sessions;
    private final View mediaPill;
    private final MarqueeText mediaText;
    private final ImageView mediaArt;
    private final ImageView mediaPaused;
    private final int mediaCap;
    private final float density;
    private final Host host;

    private MediaController media;
    /** When what's loaded stopped playing (elapsedRealtime), or 0 while it plays. */
    private long mediaStoppedAt;
    /** The song Now Playing shows (title · artist), so a new one can be told from an update to the same one. */
    private String mediaSong;
    private ValueAnimator mediaSize;
    private int mediaSizeTo;

    private final Runnable mediaLinger = this::updateMedia;

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsChanged;

    private final MediaController.Callback mediaCallback = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) { updateMedia(); }
        @Override public void onMetadataChanged(MediaMetadata metadata) { updateMedia(); }
        @Override public void onSessionDestroyed() { pickMedia(); }
    };

    NowPlayingController(Context context, Handler main, View mediaPill, MarqueeText mediaText,
            ImageView mediaArt, ImageView mediaPaused, int mediaCap, float density, Host host) {
        this.context = context;
        this.main = main;
        this.sessions = context.getSystemService(MediaSessionManager.class);
        this.mediaPill = mediaPill;
        this.mediaText = mediaText;
        this.mediaArt = mediaArt;
        this.mediaPaused = mediaPaused;
        this.mediaCap = mediaCap;
        this.density = density;
        this.host = host;
        this.sessionsChanged = controllers -> main.post(this::pickMedia);
    }

    private ComponentName mediaListener() {
        return new ComponentName(context, MediaListener.class);
    }

    void start() {
        try {
            sessions.addOnActiveSessionsChangedListener(sessionsChanged, mediaListener(), main);
        } catch (SecurityException e) {
            // No notification access yet: the pill just opens the music app
        }
        pickMedia();
    }

    void stop() {
        main.removeCallbacks(mediaLinger);
        if (mediaSize != null) mediaSize.cancel();
        try {
            sessions.removeOnActiveSessionsChangedListener(sessionsChanged);
        } catch (SecurityException ignored) {
        }
        setMedia(null);
    }

    void holdMarquee() {
        mediaText.hold();
    }

    void resumeMarquee() {
        mediaText.resume();
    }

    void runMarqueeOnce() {
        mediaText.runOnce();
    }

    /** Prefers a player that is playing right now, else the most recent session. */
    private void pickMedia() {
        List<MediaController> list;
        try {
            list = sessions.getActiveSessions(mediaListener());
        } catch (SecurityException e) {
            list = new ArrayList<>();
        }
        MediaController pick = list.isEmpty() ? null : list.get(0);
        for (MediaController c : list) {
            PlaybackState s = c.getPlaybackState();
            if (s != null && s.getState() == PlaybackState.STATE_PLAYING) { pick = c; break; }
        }
        setMedia(pick);
    }

    /**
     * The callback goes on the controller kept here. Each look at the sessions hands back a new controller,
     * even for the same player, and a controller only holds its callback weakly: one left registered on a
     * controller that was then replaced was soon thrown away, and pausing or a new song no longer showed
     * until the home screen came back.
     */
    private void setMedia(MediaController next) {
        if (next != media) {
            if (media != null) media.unregisterCallback(mediaCallback);
            if (next != null) next.registerCallback(mediaCallback, main);
            media = next;
        }
        updateMedia();
    }

    /**
     * "[prefix]Title · Artist" within the pill's text cap. If it all fits it's shown in full;
     * otherwise the artist keeps what it needs (up to 60% of the room) and the title is cut first,
     * so who's playing stays visible and the cut never lands on the separator. The prefix
     * ("Paused · ") is never cut, so playing and paused have the same structure.
     */
    private CharSequence mediaLabel(String prefix, CharSequence title, CharSequence artist) {
        String clean = cleanTitle(title);
        TextPaint paint = mediaText.getPaint();
        // The cap, not the text's max width: setWidth() made that the last song's width
        float cap = (mediaCap > 0 ? mediaCap : Math.round(200 * density)) - mediaText.getCompoundPaddingLeft()
                - mediaText.getCompoundPaddingRight() - paint.measureText(prefix);
        if (TextUtils.isEmpty(artist)) return prefix + TextUtils.ellipsize(clean, paint, cap, TextUtils.TruncateAt.END);
        float sep = paint.measureText(SEPARATOR);
        float artistWidth = paint.measureText(artist, 0, artist.length());
        if (paint.measureText(clean) + sep + artistWidth <= cap) return prefix + clean + SEPARATOR + artist;
        CharSequence a = TextUtils.ellipsize(artist, paint, Math.min(artistWidth, cap * 0.6f), TextUtils.TruncateAt.END);
        float titleRoom = cap - sep - paint.measureText(a, 0, a.length());
        CharSequence t = TextUtils.ellipsize(clean, paint, titleRoom, TextUtils.TruncateAt.END);
        return prefix + t + SEPARATOR + a;
    }

    private static String cleanTitle(CharSequence title) {
        String clean = FEATURING.matcher(title).replaceAll("").trim();
        return clean.isEmpty() ? title.toString() : clean;
    }

    /** Playing, or about to (buffering, skipping to the next song): not "stopped" for MEDIA_LINGER_MS. */
    private static boolean mediaActive(PlaybackState s) {
        if (s == null) return false;
        switch (s.getState()) {
            case PlaybackState.STATE_PLAYING:
            case PlaybackState.STATE_BUFFERING:
            case PlaybackState.STATE_CONNECTING:
            case PlaybackState.STATE_FAST_FORWARDING:
            case PlaybackState.STATE_REWINDING:
            case PlaybackState.STATE_SKIPPING_TO_NEXT:
            case PlaybackState.STATE_SKIPPING_TO_PREVIOUS:
            case PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM:
                return true;
            default:
                return false;
        }
    }

    private void updateMedia() {
        main.removeCallbacks(mediaLinger);
        MediaMetadata meta = media == null ? null : media.getMetadata();
        CharSequence title = meta == null ? null : meta.getText(MediaMetadata.METADATA_KEY_TITLE);
        if (TextUtils.isEmpty(title)) {
            // Nothing playing or paused: the pill steps aside, leaving the four round buttons
            mediaStoppedAt = 0;
            host.showMediaPill(false);
            host.updateIsland(null, null, null, false);
            return;
        }
        PlaybackState now = media.getPlaybackState();
        if (mediaActive(now)) {
            mediaStoppedAt = 0;
        } else {
            long clock = SystemClock.elapsedRealtime();
            if (mediaStoppedAt == 0) {
                // From when the player says it stopped (it may have stopped before Glass Pro Launcher looked)
                long said = now != null ? now.getLastPositionUpdateTime() : 0;
                mediaStoppedAt = said > 0 && said <= clock ? said : clock;
            }
            long left = mediaStoppedAt + MEDIA_LINGER_MS - clock;
            if (left <= 0) { // stopped a minute ago: gone until it plays again
                host.showMediaPill(false);
                host.updateIsland(null, null, null, false);
                return;
            }
            main.postDelayed(mediaLinger, left);
        }
        host.showMediaPill(true);
        boolean isPlaying = now != null && now.getState() == PlaybackState.STATE_PLAYING;
        // Paused shows as the badge on the art (below), so the text keeps its room for the title; screen
        // readers still hear it
        CharSequence by = meta.getText(MediaMetadata.METADATA_KEY_ARTIST);
        String clean = cleanTitle(title);
        String whole = TextUtils.isEmpty(by) ? clean : clean + SEPARATOR + by;
        boolean newSong = !whole.equals(mediaSong);
        mediaSong = whole;
        CharSequence label = mediaLabel("", title, by);
        mediaText.setTexts(label, whole);
        // As wide as the (shortened) title and artist, so the text ends as far in from the pill's end as the art
        // starts; a name cut short slides once to show the rest
        sizeMediaText((int) Math.ceil(mediaText.getPaint().measureText(label, 0, label.length()))
                + mediaText.getCompoundPaddingLeft() + mediaText.getCompoundPaddingRight());
        if (newSong && !host.isCompactFolded()) mediaText.runOnce();
        mediaPill.setContentDescription(isPlaying ? null
                : context.getString(R.string.media_paused) + SEPARATOR + whole);

        Bitmap art = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        if (art != null) mediaArt.setImageBitmap(art);
        else mediaArt.setImageResource(R.drawable.ic_music);

        PlaybackState state = media.getPlaybackState();
        boolean playing = state != null && state.getState() == PlaybackState.STATE_PLAYING;
        // Paused: a pause badge on the art, with the art and text dimmed a little
        mediaPaused.setVisibility(playing ? View.GONE : View.VISIBLE);
        mediaArt.setAlpha(playing ? 1f : 0.5f);
        mediaText.setRestAlpha(playing ? 1f : 0.75f);
        CharSequence artist = meta.getText(MediaMetadata.METADATA_KEY_ARTIST);
        host.updateIsland(cleanTitle(title), artist, art, playing);
        host.updateHintBar();
    }

    /**
     * Now Playing's text springs to its new width (a new song), as the time pill does; the buttons beside it
     * move with it. Hidden, or not laid out yet, it just takes the width.
     */
    private void sizeMediaText(int to) {
        // The player sends updates often (each second, for some): the same width carries on springing
        if (mediaSize != null && mediaSize.isRunning() && to == mediaSizeTo) return;
        if (mediaSize != null) mediaSize.cancel();
        mediaSizeTo = to;
        int from = mediaText.getWidth();
        if (from == 0 || from == to || !mediaPill.isShown()) {
            mediaText.setWidth(to);
            return;
        }
        mediaSize = ValueAnimator.ofInt(from, to);
        mediaSize.setDuration(560);
        mediaSize.setInterpolator(new OvershootInterpolator(1.6f));
        mediaSize.addUpdateListener(a -> mediaText.setWidth((int) a.getAnimatedValue()));
        mediaSize.start();
    }

    /**
     * The remote's rewind and fast-forward keys (and skip back / forward, on remotes that have those) on the
     * home screen: previous and next song or video in what's playing or paused. Players often ignore those
     * keys from the background (Spotify does), while they all take previous and next. One step per press,
     * however long it's held. Anything else (nothing loaded, or a player without previous/next) goes on to
     * the system as before.
     */
    boolean skipKey(KeyEvent event) {
        int key = event.getKeyCode();
        boolean next = key == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || key == KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD;
        if (!next && key != KeyEvent.KEYCODE_MEDIA_REWIND && key != KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD) return false;
        PlaybackState state = media == null ? null : media.getPlaybackState();
        if (state == null || media.getMetadata() == null) return false;
        if (!mediaActive(state) && state.getState() != PlaybackState.STATE_PAUSED) return false;
        long need = next ? PlaybackState.ACTION_SKIP_TO_NEXT : PlaybackState.ACTION_SKIP_TO_PREVIOUS;
        if ((state.getActions() & need) == 0) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            if (next) media.getTransportControls().skipToNext();
            else media.getTransportControls().skipToPrevious();
        }
        return true; // its up and repeats too, so the system doesn't act on the same press
    }

    void openMediaApp() {
        String pkg = media != null ? media.getPackageName() : null;
        if (pkg == null) {
            host.notice(context.getString(R.string.media_nothing));
            return;
        }
        PackageManager pm = context.getPackageManager();
        Intent open = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (open == null) open = pm.getLaunchIntentForPackage(pkg);
        if (open == null) {
            host.notice(context.getString(R.string.notice_cant_open_app));
            return;
        }
        host.launch(open);
    }
}
