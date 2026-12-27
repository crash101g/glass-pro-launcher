package com.glassprolauncher;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.util.Log;
import android.util.LruCache;
import android.util.Property;
import android.view.Gravity;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Hardened fork: the Photos screensaver (Settings › Screensaver › Photos, a runtime opt-in, off by default). A new
 * photo every 10, 20 or 30 seconds, slowly moving and blended into the next, in a new random order each round, with only its place (or
 * subject) in the corner, and the date and time in the other if wanted. The remote's Right and Left go to the next and previous photo. Photographers and licences are kept in the list, not shown.
 * The pictures are finalists of Wikimedia Commons' Picture of the Year votes, listed in assets/photos.txt and
 * fetched from thumb.wikimedia.org: only from that list, and nothing is saved on the TV.
 */
final class PhotoShow extends FrameLayout {

    private static final String TAG = "Screensaver";
    private static final String HOST = "https://thumb.wikimedia.org/wikipedia/commons/thumb/";
    static final int[] SECONDS = {30, 20, 10}; // Slow, Medium, Fast
    private static final int DEFAULT_SECONDS = 10;
    static final String CLOCK_OFF = "off", CLOCK_DATE = "date", CLOCK_TIME = "time", CLOCK_BOTH = "both";
    static final String[] CLOCKS = {CLOCK_OFF, CLOCK_DATE, CLOCK_TIME, CLOCK_BOTH};
    private static final String CLOCK_FILE = "photos-clock.txt";
    private static final String SECONDS_FILE = "photos-seconds.txt";
    private static final long FADE = 2_500;
    private static final long REMOTE_FADE = 700; // Left and Right shouldn't feel slow
    private static final float ZOOM = 0.06f;
    private static final int RECENT_BYTES = 32 << 20; // about 14 photos
    private static final int MAX_FAILURES = 3;

    static final class Photo {
        final String path, title, credit;

        Photo(String path, String title, String credit) {
            this.path = path;
            this.title = title;
            this.credit = credit;
        }

        /** The 4K size (Wikimedia only serves set widths). See decode for why, even on a 1080p screen. */
        String url() {
            return HOST + path + "/3840px-" + path.substring(path.lastIndexOf('/') + 1);
        }
    }

    /** Reads assets/photos.txt: "path|title|photographer · licence" lines, # for comments. */
    static List<Photo> parse(InputStream in) throws IOException {
        List<Photo> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                String[] p = line.split("\\|");
                if (!line.startsWith("#") && p.length == 3) out.add(new Photo(p[0], p[1], p[2]));
            }
        }
        return out;
    }

    /** Seconds each photo stays up. A file, not a preference: the screensaver runs in its own process. */
    static int seconds(Context context) {
        return validSeconds(read(context, SECONDS_FILE));
    }

    static void setSeconds(Context context, int seconds) {
        write(context, SECONDS_FILE, String.valueOf(seconds));
    }

    /** One of SECONDS, or the default for anything else. */
    static int validSeconds(String text) {
        for (int s : SECONDS) if (String.valueOf(s).equals(text)) return s;
        return DEFAULT_SECONDS;
    }

    /** What the clock over the photos shows: one of CLOCKS. */
    static String clock(Context context) {
        return validClock(read(context, CLOCK_FILE));
    }

    static void setClock(Context context, String clock) {
        write(context, CLOCK_FILE, clock);
    }

    static String validClock(String text) {
        for (String c : CLOCKS) if (c.equals(text)) return c;
        return CLOCK_OFF;
    }

    /** The first line of one of the settings files; null if it was never set. */
    private static String read(Context context, String name) {
        try (BufferedReader r = new BufferedReader(new FileReader(new File(context.getFilesDir(), name)))) {
            return r.readLine();
        } catch (IOException e) {
            return null;
        }
    }

    private static void write(Context context, String name, String value) {
        try (FileWriter w = new FileWriter(new File(context.getFilesDir(), name))) {
            w.write(value);
        } catch (IOException e) {
            Log.w(TAG, name + ": " + e);
        }
    }

    private final long every; // ms each photo stays up
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Runnable onFailed;
    private final Random random = new Random();
    private final FrameLayout stack; // the photos, newest last
    private final TextView caption;
    /** Recently shown photos as downloaded (JPEG), so going back needs no new download. In memory only. */
    private final LruCache<String, byte[]> recent = new LruCache<String, byte[]>(RECENT_BYTES) {
        @Override
        protected int sizeOf(String url, byte[] jpeg) {
            return jpeg.length;
        }
    };

    private final List<Photo> all = new ArrayList<>();
    private final List<Photo> order = new ArrayList<>(); // shuffled rounds, extended as needed
    private int current = -1; // index in order of the photo on screen
    private int target = -1; // index of the one being loaded, or loaded and waiting in ready
    private Bitmap ready;
    private boolean due = true; // show the target as soon as it has loaded
    private boolean byRemote; // the pending change was asked for with Left or Right
    private volatile int request; // the newest load; older ones are dropped
    private boolean stopped;
    private int failures;

    private final Runnable timeUp = () -> {
        due = true;
        if (ready != null) show();
    };

    /** onFailed: called when 3 photos in a row couldn't be loaded (offline). */
    PhotoShow(Context context, Runnable onFailed) {
        super(context);
        this.onFailed = onFailed;
        every = seconds(context) * 1000L;
        setBackgroundColor(Color.BLACK);
        stack = new FrameLayout(context);
        addView(stack, new LayoutParams(-1, -1));
        float dp = getResources().getDisplayMetrics().density;
        caption = new TextView(context);
        caption.setTextColor(0xCCFFFFFF);
        caption.setTextSize(12);
        caption.setShadowLayer(3 * dp, 0, dp, 0xCC000000);
        LayoutParams lp = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        lp.setMargins((int) (32 * dp), 0, (int) (32 * dp), (int) (22 * dp));
        addView(caption, lp);
        addClock(clock(context), dp);
    }

    /** The time over the date, or either alone, bottom right. They keep themselves up to date (TextClock). */
    private void addClock(String show, float dp) {
        if (show.equals(CLOCK_OFF)) return;
        // Glass's language, not the TV's; this process shows nothing but the screensaver
        Locale locale = Lang.wrap(getContext()).getResources().getConfiguration().getLocales().get(0);
        Locale.setDefault(locale);
        // A soft shade along the bottom, so the clock stays readable on a bright photo (under the texts)
        View shade = new View(getContext());
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0x99000000, 0x4D000000, 0}));
        addView(shade, indexOfChild(caption), new LayoutParams(-1, (int) (150 * dp), Gravity.BOTTOM));
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.END);
        if (!show.equals(CLOCK_DATE)) box.addView(clockText("h:mm", "H:mm", 54, clockDigits(), dp), new LinearLayout.LayoutParams(-2, -2));
        if (!show.equals(CLOCK_TIME)) {
            String date = DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM")
                    .replaceAll("([^\\sE,])(E+)$", "$1 $2"); // as on the home screen: a space before the weekday
            LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(-2, -2);
            // The fonts' own line spacing leaves about 20 dp between the time and the date: half of that
            if (show.equals(CLOCK_BOTH)) under.topMargin = (int) (-10 * dp);
            box.addView(clockText(date, date, 16, Fonts.outfit(getContext(), 500), dp), under);
        }
        LayoutParams lp = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        lp.setMargins(0, 0, (int) (32 * dp), (int) (20 * dp));
        addView(box, lp);
    }

    /**
     * Outfit Light, digits and colon only (cut from Outfit.ttf with fontTools: wght=300). Fire OS 6 can't set a
     * variable font's weight and draws Outfit.ttf at its thinnest, too faint over a photo.
     */
    private Typeface clockDigits() {
        return Typeface.createFromAsset(getContext().getAssets(), "fonts/OutfitClock-Light.ttf");
    }

    private TextClock clockText(String format12, String format24, int sp, Typeface font, float dp) {
        TextClock t = new TextClock(getContext());
        t.setFormat12Hour(format12);
        t.setFormat24Hour(format24);
        t.setTypeface(font);
        t.setTextSize(sp);
        t.setTextColor(0xF2FFFFFF);
        t.setShadowLayer(5 * dp, 0, dp, 0xB0000000);
        t.setPadding((int) (6 * dp), 0, 0, 0); // room for the shadow
        return t;
    }

    void start() {
        try {
            all.addAll(parse(getContext().getAssets().open("photos.txt")));
        } catch (IOException e) {
            Log.w(TAG, "photo list: " + e);
        }
        if (all.isEmpty()) main.post(onFailed);
        else load(0);
    }

    void stop() {
        stopped = true;
        request++;
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
        caption.animate().cancel();
        for (int i = 0; i < stack.getChildCount(); i++) stopMotion(stack.getChildAt(i));
    }

    /** The remote's Right (1) and Left (-1). Quick presses add up. */
    void go(int step) {
        if (stopped || current < 0) return; // the first photo isn't up yet
        int index = (due ? target : current) + step;
        if (index < 0) return; // already at the first photo
        due = true;
        byRemote = true;
        if (index != target) load(index);
        else if (ready != null) show();
    }

    /** Loads the photo at this place in the order, and shows it once it is due. */
    private void load(int index) {
        while (order.size() <= index) {
            List<Photo> round = new ArrayList<>(all);
            Collections.shuffle(round);
            order.addAll(round);
        }
        target = index;
        ready = null;
        int id = ++request;
        Photo photo = order.get(index);
        String url = photo.url();
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        io.execute(() -> {
            if (id != request) return; // skipped past meanwhile
            Bitmap bitmap = null;
            try {
                byte[] jpeg = recent.get(url);
                if (jpeg == null) recent.put(url, jpeg = fetch(url));
                bitmap = decode(jpeg, screenWidth);
            } catch (IOException | OutOfMemoryError e) {
                Log.w(TAG, "photo failed: " + photo.title + ": " + e);
            }
            Bitmap loaded = bitmap;
            main.post(() -> {
                if (id == request && !stopped) loaded(loaded);
            });
        });
    }

    private static byte[] fetch(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10_000);
        c.setReadTimeout(15_000);
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 20);
                byte[] buffer = new byte[32 * 1024];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                return out.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }

    /**
     * The photo at 4/3 of the screen's width, cut to 16:9. A moving photo needs those spare pixels: with exactly one
     * per screen pixel, the slow zoom blends neighbours by a different amount across the picture, and bands of sharp
     * and soft detail crawl over it. Not bigger: three of these must fit in Fire OS 6's 48 MB texture cache.
     */
    private static Bitmap decode(byte[] jpeg, int screenWidth) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, o);
        if (o.outWidth <= 0) throw new IOException("not a picture");
        o.inJustDecodeBounds = false;
        o.inScaled = true; // scales while decoding, by inTargetDensity / inDensity
        o.inDensity = o.outWidth;
        o.inTargetDensity = Math.min(o.outWidth, screenWidth * 4 / 3);
        Bitmap whole = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, o);
        if (whole == null) throw new IOException("not a picture");
        int height = Math.min(whole.getHeight(), whole.getWidth() * 9 / 16);
        Bitmap cut = Bitmap.createBitmap(whole, 0, (whole.getHeight() - height) / 2, whole.getWidth(), height);
        if (cut != whole) whole.recycle();
        cut.setDensity(Bitmap.DENSITY_NONE);
        cut.prepareToDraw(); // uploads it to the GPU now, not in the first frame of the blend
        return cut;
    }

    private void loaded(Bitmap bitmap) {
        if (bitmap != null) {
            failures = 0;
            ready = bitmap;
            if (due) show();
        } else if (++failures >= MAX_FAILURES) {
            onFailed.run();
        } else if (target > current) {
            order.remove(target); // the one after it moves up
            load(target);
        } else { // going back failed: stay on this photo and carry on from here
            due = false;
            byRemote = false;
            main.removeCallbacks(timeUp);
            main.postDelayed(timeUp, every);
            load(current + 1);
        }
    }

    /** Blends the loaded photo in over whatever is up, even if that is still blending in itself. */
    private void show() {
        long fade = byRemote ? REMOTE_FADE : FADE;
        current = target;
        due = false;
        byRemote = false;

        ImageView photo = new ImageView(getContext());
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photo.setImageBitmap(ready);
        ready = null;
        photo.setAlpha(0f);
        stack.addView(photo, new LayoutParams(-1, -1));
        startMotion(photo, every + 2 * FADE);
        photo.animate().alpha(1f).setDuration(fade).setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(() -> {
                    if (stopped) return;
                    while (stack.getChildAt(0) != photo) { // everything it now covers
                        stopMotion(stack.getChildAt(0));
                        stack.removeViewAt(0);
                    }
                    if (target == current) load(current + 1);
                }).start();

        String text = order.get(current).title;
        caption.animate().alpha(0f).setDuration(fade / 2).withEndAction(() -> {
            caption.setText(text);
            caption.animate().alpha(1f).setDuration(fade / 2).start();
        }).start();
        main.removeCallbacks(timeUp);
        main.postDelayed(timeUp, every);
    }

    /** A slow zoom in or out with a slight drift, so photos keep moving through the blend. */
    private void startMotion(View photo, long duration) {
        boolean in = random.nextBoolean();
        double angle = random.nextDouble() * 2 * Math.PI;
        // The drift grows with the zoom and stays inside what the zoom adds at the edges
        float dx = (float) Math.cos(angle) * getWidth() * ZOOM / 2 * 0.8f;
        float dy = (float) Math.sin(angle) * getHeight() * ZOOM / 2 * 0.8f;
        ObjectAnimator motion = ObjectAnimator.ofPropertyValuesHolder(photo,
                range(View.SCALE_X, 1f, 1f + ZOOM, in), range(View.SCALE_Y, 1f, 1f + ZOOM, in),
                range(View.TRANSLATION_X, 0f, dx, in), range(View.TRANSLATION_Y, 0f, dy, in));
        motion.setInterpolator(new LinearInterpolator());
        motion.setDuration(duration);
        photo.setTag(motion);
        motion.start();
    }

    private static PropertyValuesHolder range(Property<View, Float> property, float near, float far, boolean in) {
        return PropertyValuesHolder.ofFloat(property, in ? near : far, in ? far : near);
    }

    private static void stopMotion(View photo) {
        photo.animate().cancel();
        ((ObjectAnimator) photo.getTag()).cancel();
    }
}
