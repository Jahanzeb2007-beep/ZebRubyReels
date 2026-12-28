package com.zeb.rubyreels;
import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.media.*;
import android.os.*;
import android.view.*;
import java.util.*;

public class GameView extends View {
  static { System.loadLibrary("game"); }
  static native int chance(long day, int i);
  static native int pay(int i);
  static native int spin(long day);
  final long[] CHIP = {10000, 50000, 100000, 500000, 1000000};
  final String[] NAME = {"Lemon", "Cherry", "Bell", "Crown", "Ruby", "Seven"};
  final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
  final Random rnd = new Random();
  final Bitmap loading, board, winners;
  final Bitmap[] sym = new Bitmap[6];
  Bitmap dp;
  final SharedPreferences sp;
  final SoundPool pool; final int sClick, sStop, sWin, sLose; MediaPlayer music;
  final Vibrator vib;
  final String uid, uname;
  long coins, won, stake, started = SystemClock.elapsedRealtime(), spinAt = -1, popAt;
  int chip, panel, stopped;                 // panel: 1 winners, 2 rules, 3 settings
  boolean sfx, bgm, buzz, resumed = true;
  final int[][] strip = new int[3][40];
  final List<Object[]> ranks = new ArrayList<>();
  float s, ox, oy;

  public GameView(Activity a) {
    super(a);
    loading = bmp(R.drawable.loading); board = bmp(R.drawable.board); winners = bmp(R.drawable.winners);
    int[] ids = {R.drawable.s0, R.drawable.s1, R.drawable.s2, R.drawable.s3, R.drawable.s4, R.drawable.s5};
    for (int i = 0; i < 6; i++) sym[i] = bmp(ids[i]);
    sp = a.getSharedPreferences("reels", 0);
    coins = sp.getLong("coins", 1000000); chip = sp.getInt("chip", 0);
    sfx = sp.getBoolean("sfx", true); bgm = sp.getBoolean("bgm", true); buzz = sp.getBoolean("buzz", true);
    int my = sp.getInt("id", 0);
    if (my == 0) { my = 1000000 + rnd.nextInt(9000000); sp.edit().putInt("id", my).apply(); }
    Intent in = a.getIntent();       // the Zeb Voice app passes these
    String v = in.getStringExtra("userId"); uid = v == null ? "" + my : v;
    v = in.getStringExtra("userName"); uname = v == null || v.isEmpty() ? "Player" : v;
    v = in.getStringExtra("dpPath"); if (v != null) dp = BitmapFactory.decodeFile(v);
    pool = new SoundPool.Builder().setMaxStreams(6).build();
    sClick = pool.load(a, R.raw.click, 1); sStop = pool.load(a, R.raw.stop, 1);
    sWin = pool.load(a, R.raw.win, 1); sLose = pool.load(a, R.raw.lose, 1);
    music = MediaPlayer.create(a, R.raw.song);
    if (music != null) { music.setLooping(true); music.setVolume(.7f, .7f); }
    vib = (Vibrator) a.getSystemService(Context.VIBRATOR_SERVICE);
    for (int r = 0; r < 3; r++) for (int i = 0; i < 40; i++) strip[r][i] = rnd.nextInt(6);
  }
  Bitmap bmp(int id) { return BitmapFactory.decodeResource(getResources(), id); }
  void pause() { resumed = false; if (music != null && music.isPlaying()) music.pause(); }
  void resume() { resumed = true; invalidate(); }
  boolean back() { if (panel == 0) return false; panel = 0; invalidate(); return true; }
  void play(int id) { if (sfx) pool.play(id, 1, 1, 1, 0, 1); }
  long day() { return System.currentTimeMillis() / 86400000L; }
  void save() {
    sp.edit().putLong("coins", coins).putInt("chip", chip).putBoolean("sfx", sfx)
      .putBoolean("bgm", bgm).putBoolean("buzz", buzz).apply();
  }
  String money(long v) { return v >= 1000000 ? String.format(Locale.US, "%.2fM", v / 1e6) : v >= 1000 ? v / 1000 + "K" : "" + v; }

  void text(Canvas c, String t, float x, float y, float size, int col) {
    p.setTextSize(size); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
    p.setColor(col); p.setShadowLayer(6, 0, 4, 0xaa000000);
    c.drawText(t, x, y + size * .35f, p); p.clearShadowLayer();
  }
  void rect(Canvas c, float l, float t, float r, float b, float round, int col) { p.setColor(col); c.drawRoundRect(l, t, r, b, round, round, p); }
  void glow(Canvas c, float x, float y, float r, int col) {
    p.setColor(0xff000000); p.setShader(new RadialGradient(x, y, r, col, col & 0xffffff, Shader.TileMode.CLAMP));
    c.drawCircle(x, y, r, p); p.setShader(null);
  }
  void image(Canvas c, Bitmap b, float x, float y, float w, float h) {
    p.setColor(0xff000000); c.drawBitmap(b, null, new RectF(x - w / 2, y - h / 2, x + w / 2, y + h / 2), p);
  }
  void fit(Canvas c, float w) {   // whole design on screen, no stretching
    s = Math.min(getWidth() / w, getHeight() / 2576f);
    ox = (getWidth() - w * s) / 2; oy = (getHeight() - 2576 * s) / 2;
    c.translate(ox, oy); c.scale(s, s);
  }
  void sparkles(Canvas c, long now, float w) {
    for (int i = 0; i < 22; i++) {
      float a = .5f + .5f * (float) Math.sin(now / 280.0 + i * 1.9);
      glow(c, i * 397 % (int) w, i * 911 % 2500, 6 + 18 * a, ((int) (220 * a) << 24) | 0xffe9a0);
    }
  }

  void startSpin() {
    if (spinAt >= 0) return;
    if (coins < CHIP[chip]) { while (chip > 0 && coins < CHIP[chip]) chip--; if (coins < CHIP[chip]) coins = 1000000; }
    stake = CHIP[chip]; coins -= stake;
    int hit = spin(day());
    int[] out = new int[3];
    if (hit >= 0) Arrays.fill(out, hit);
    else do for (int r = 0; r < 3; r++) out[r] = rnd.nextInt(6); while (out[0] == out[1] && out[1] == out[2]);
    for (int r = 0; r < 3; r++) {
      int end = last(r);
      int[] next = new int[40];
      for (int i = 0; i < 40; i++) next[i] = rnd.nextInt(6);
      for (int i = -1; i <= 1; i++) next[1 + i] = strip[r][end + i];
      next[last(r)] = out[r]; strip[r] = next;
    }
    won = hit < 0 ? 0 : stake * pay(hit);
    ranks.clear();
    if (won > 0) ranks.add(new Object[]{uname, won, true});
    for (int b = 1; b <= 5; b++) { int h = spin(day()); if (h >= 0) ranks.add(new Object[]{"Bot " + b, CHIP[rnd.nextInt(3)] * pay(h), false}); }
    Collections.sort(ranks, (x, y) -> Long.compare((Long) y[1], (Long) x[1]));
    coins += won; save(); coins -= won;      // result is saved even if the app closes
    spinAt = SystemClock.elapsedRealtime(); stopped = 0; popAt = 0; play(sClick);
  }
  int last(int r) { return 19 + r * 8; }     // index where reel r stops

  protected void onDraw(Canvas c) {
    long now = SystemClock.elapsedRealtime();
    c.drawColor(0xff35050f);
    float load = (now - started) / 3000f;
    if (load < 1) {
      fit(c, 1159); image(c, loading, 579.5f, 1288, 1159, 2576); sparkles(c, now, 1159);
      glow(c, 580, 1180, 640, ((int) (40 + 30 * Math.sin(now / 250.0)) << 24) | 0xffc040);
      p.setColor(0xff000000); p.setShader(new LinearGradient(220, 0, 940, 0, 0xffd0001c, 0xffffc53a, Shader.TileMode.CLAMP));
      c.drawRoundRect(220, 2036, 220 + 720 * load, 2100, 30, 30, p); p.setShader(null);
      glow(c, 220 + 720 * load, 2068, 70, 0xfffff0b0);
      text(c, "Loading... " + (int) (load * 100) + "%", 580, 1930, 70, 0xffffe29a);
      postInvalidateOnAnimation(); return;
    }
    if (music != null && resumed) { if (bgm && !music.isPlaying()) music.start(); else if (!bgm && music.isPlaying()) music.pause(); }
    if (panel == 1) drawWinners(c, now); else drawBoard(c, now);
    if (resumed) postInvalidateOnAnimation();
  }

  void drawBoard(Canvas c, long now) {
    fit(c, 1159); image(c, board, 579.5f, 1288, 1159, 2576);
    long el = spinAt < 0 ? 0 : now - spinAt;
    int[] left = {195, 468, 745};
    for (int r = 0; r < 3; r++) {
      long dur = 1600 + r * 500;
      float k = spinAt < 0 ? 1 : Math.min(1, el / (float) dur), e = 1 - (1 - k) * (1 - k) * (1 - k);
      float pos = spinAt < 0 ? last(r) : 1 + (last(r) - 1) * e;
      if (spinAt >= 0 && k >= 1 && stopped == r) { stopped++; play(sStop); if (buzz) vib.vibrate(25); }
      c.save(); c.clipRect(left[r], 1064, left[r] + 224, 1510);
      for (int i = (int) pos - 2; i <= (int) pos + 2; i++) {
        if (i < 0 || i >= 40) continue;
        float d = (i - pos) * 195, squash = (float) Math.cos(Math.max(-1.3f, Math.min(1.3f, d / 300)));
        image(c, sym[strip[r][i]], left[r] + 112, 1288 + d * (.75f + .25f * squash), 190, 190 * squash);
      }
      p.setColor(0xff000000);
      p.setShader(new LinearGradient(0, 1064, 0, 1510, new int[]{0xaa3a1800, 0, 0, 0xaa3a1800}, new float[]{0, .28f, .72f, 1}, Shader.TileMode.CLAMP));
      c.drawRect(left[r], 1064, left[r] + 224, 1510, p); p.setShader(null); c.restore();
    }
    if (spinAt >= 0 && el >= 2600) {
      spinAt = -1; coins += won;
      if (won > 0) { popAt = now + 900; play(sWin); if (buzz) vib.vibrate(250); } else play(sLose);
    }
    if (popAt > 0 && now >= popAt && panel == 0) { popAt = 0; panel = 1; }
    rect(c, 430, 1975, 730, 2068, 20, 0xff3a0610);
    text(c, "BET " + money(CHIP[chip]), 580, 2022, 54, 0xffffe29a);
    text(c, money(coins), 605, 290, 66, 0xffffe29a); image(c, sym[4], 430, 290, 70, 70);
    String msg = spinAt >= 0 ? "Good luck!" : won > 0 ? "WIN +" + money(won) : stake > 0 ? "Try again" : "Press SPIN";
    text(c, msg, 580, 1815, 64, 0xff5a0814);
    if (spinAt < 0 && won > 0) { glow(c, 580, 1288, 420, ((int) (50 + 40 * Math.sin(now / 90.0)) << 24) | 0xffd040); confetti(c, now, 1159); }
    float shine = now % 2400 / 1200f;
    if (spinAt < 0 && shine < 1) glow(c, 340 + 480 * shine, 2225, 60, 0x99ffffff);
    sparkles(c, now, 1159);
    if (!sfx) { p.setStrokeWidth(14); p.setColor(0xffff5050); c.drawLine(925, 440, 1010, 525, p); }
    if (panel >= 2) sheet(c);
  }

  void confetti(Canvas c, long now, int w) {
    for (int i = 0; i < 50; i++) {
      c.save(); c.translate(i * 173 % w, (now * (3 + i % 4) / 8 + i * 197) % 2576); c.rotate(now / 6 + i * 40);
      rect(c, -8, -16, 8, 16, 3, i % 3 == 0 ? 0xffff2b4f : 0xffffd34d); c.restore();
    }
  }

  void sheet(Canvas c) {
    rect(c, 50, 420, 1109, 2300, 50, 0xfff4c95d); rect(c, 62, 432, 1097, 2288, 42, 0xfa2a0410);
    glow(c, 1030, 500, 55, 0xffff3050); text(c, "X", 1030, 500, 60, -1);
    int gold = 0xffffe29a;
    if (panel == 3) {
      text(c, "SETTINGS", 580, 600, 80, gold);
      String[] n = {"Sound", "Music", "Vibration"}; boolean[] on = {sfx, bgm, buzz};
      for (int i = 0; i < 3; i++) {
        float y = 850 + i * 220;
        text(c, n[i], 350, y, 62, -1);
        rect(c, 690, y - 55, 910, y + 55, 55, on[i] ? 0xff1faa55 : 0xff6a5058);
        p.setColor(-1); c.drawCircle(on[i] ? 855 : 745, y, 45, p);
      }
      if (dp != null) image(c, dp, 580, 1650, 220, 220);
      text(c, uname, 580, 1830, 56, -1); text(c, "ID " + uid, 580, 1910, 48, gold);
      return;
    }
    text(c, "HOW TO PLAY", 580, 530, 72, gold);
    text(c, "Zeb Voice - Zeb Ruby Reels", 580, 620, 46, -1);
    text(c, "Official game, verified by Zeb Voice", 580, 690, 38, gold);
    String[] rules = {"1. Choose your bet with - and +", "2. Press SPIN, the bet is taken", "3. Three same symbols on the red line win",
      "4. Win = bet x the number below", "Losing reels are random, with no match", "Bot players are computer players"};
    for (int i = 0; i < 6; i++) text(c, rules[i], 580, 790 + i * 72, 40, -1);
    text(c, "Today's chances (same for all)", 580, 1270, 46, gold);
    int total = 0;
    for (int i = 5; i >= 0; i--) {
      float y = 1370 + (5 - i) * 110; int ch = chance(day(), i); total += ch;
      image(c, sym[i], 180, y, 95, 95); text(c, NAME[i], 390, y, 46, -1);
      text(c, "x" + pay(i), 650, y, 50, gold);
      text(c, String.format(Locale.US, "%.2f%%", ch / 100f), 900, y, 46, -1);
    }
    text(c, String.format(Locale.US, "Any win: %.2f%%", total / 100f), 580, 2040, 44, gold);
    text(c, "Below 10K you get 1,000,000 free Ruby", 580, 2130, 38, -1);
    text(c, "Ruby is a game reward with no cash value", 580, 2200, 38, -1);
  }

  void drawWinners(Canvas c, long now) {
    fit(c, 1449); image(c, winners, 724.5f, 1288, 1449, 2576);
    int brown = 0xff5a0814;
    text(c, "THIS SPIN", 725, 830, 56, brown);
    text(c, "You won " + money(won), 725, 1030, 76, brown);
    float[][] at = {{725, 1313, 1436}, {418, 1380, 1505}, {1030, 1425, 1550}};
    for (int i = 0; i < 3 && i < ranks.size(); i++) {
      Object[] w = ranks.get(i); float x = at[i][0], y = at[i][1];
      p.setColor(i == 0 ? 0xffb8860b : i == 1 ? 0xff5f6f8a : 0xff8a4b2a); c.drawCircle(x, y, 78, p);
      if ((Boolean) w[2] && dp != null) {
        c.save(); Path o = new Path(); o.addCircle(x, y, 78, Path.Direction.CW); c.clipPath(o);
        image(c, dp, x, y, 156, 156); c.restore();
      } else text(c, ((String) w[0]).substring(0, 1).toUpperCase(), x, y, 90, -1);
      String n = (String) w[0];
      text(c, n.length() > 10 ? n.substring(0, 10) : n, x, at[i][2], 40, brown);
      text(c, money((Long) w[1]), x, 1828, 50, -1);
    }
    confetti(c, now, 1449); sparkles(c, now, 1449);
  }

  public boolean onTouchEvent(MotionEvent e) {
    if (e.getAction() != MotionEvent.ACTION_DOWN || SystemClock.elapsedRealtime() - started < 3000) return true;
    float x = (e.getX() - ox) / s, y = (e.getY() - oy) / s;
    if (panel == 1) {
      if (near(x, y, 487, 2077, 210, 80)) panel = 0;
      else if (near(x, y, 962, 2077, 210, 80)) { panel = 0; startSpin(); }
    } else if (panel >= 2) {
      if (near(x, y, 1030, 500, 80, 80)) panel = 0;
      if (panel == 3) for (int i = 0; i < 3; i++) if (near(x, y, 800, 850 + i * 220, 150, 80)) {
        if (i == 0) sfx = !sfx; else if (i == 1) bgm = !bgm; else buzz = !buzz;
        save(); play(sClick);
      }
    } else if (spinAt < 0) {
      if (near(x, y, 580, 2270, 290, 120)) startSpin();
      else if (near(x, y, 236, 2022, 80, 80)) { chip = Math.max(0, chip - 1); play(sClick); }
      else if (near(x, y, 924, 2022, 80, 80)) { chip = Math.min(4, chip + 1); play(sClick); }
      else if (near(x, y, 192, 288, 80, 80)) ((Activity) getContext()).finish();
      else if (near(x, y, 966, 288, 80, 80)) { panel = 3; play(sClick); }
      else if (near(x, y, 192, 482, 80, 80)) { panel = 2; play(sClick); }
      else if (near(x, y, 966, 482, 80, 80)) { sfx = !sfx; save(); play(sClick); }
      popAt = panel > 1 ? 0 : popAt;
    }
    return true;
  }
  boolean near(float x, float y, float cx, float cy, float w, float h) { return Math.abs(x - cx) < w && Math.abs(y - cy) < h; }
}
