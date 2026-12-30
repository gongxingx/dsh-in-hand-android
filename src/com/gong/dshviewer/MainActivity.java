package com.gong.dshviewer;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.ValueCallback;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

public class MainActivity extends Activity {
  private FrameLayout root, webHost;
  private ScrollView pairingScroll;
  private LinearLayout pairing;
  private WebView web;
  private EditText addrEdit, codeEdit;
  private ProgressBar prog;
  private SharedPreferences prefs;
  private View scrim;
  private LinearLayout drawer, drawerSessions;
  private TextView drawerLine;
  private int drawerW = 0;
  private boolean drawerOpen = false;
  private TextView leaseView;
  private static final int COOKIE_DAYS = 180;
  // 会话列表分页: 每次只加载 6 个(含标题), 底部"加载更多"再取下一页
  private JSONArray sessCache;
  private JSONObject sessTitleCache = new JSONObject();
  private int sessShown = 0;
  private boolean sessLoading = false;
  private TextView sessMoreView;
  private static final int SESS_PAGE = 6;
  private static final String LAN = "http://192.168.1.2:3099";
  private static final String TUN = "http://10.8.0.2:3099";
  private static final int C_BG = 0xFFF6F7FA;
  private static final int C_CARD = 0xFFFFFFFF;
  private static final int C_DARK = 0xFF16233F;
  private static final int C_SUB = 0xFF7A8494;
  private static final int C_FAINT = 0xFFA6ADB8;
  private static final int C_STROKE = 0xFFE3E7EE;
  private static final int C_P1 = 0xFF3E6FD9;
  private static final int C_P2 = 0xFF2E5BFF;
  private static final int C_LINE = 0xFFEDF0F4;
  private boolean pendingResume = false;
  private static final int REQ_FILE = 1002;
  private static final int REQ_PERM_MEDIA = 1003;
  private static final int REQ_SCAN_SHOT = 1004;
  private Uri scanUri;
  private Runnable mediaPermThen;
  private ValueCallback<Uri[]> fileCallback;
  private Uri cameraUri;

  // ---------- 设计系统 ----------
  /** 手机基线密度 3.5(1260px 宽); 把设计时的 px 换算到当前设备, 各设备物理尺寸一致 */
  private float dpx(float v) { return v * getResources().getDisplayMetrics().density / 3.5f; }
  private int dpi(float v) { return Math.round(dpx(v)); }
  private boolean isTablet() { return getResources().getConfiguration().smallestScreenWidthDp >= 600; }
  private int dfltDrawerW() {
    int sw = getResources().getDisplayMetrics().widthPixels;
    float density = getResources().getDisplayMetrics().density;
    return Math.min((int) (sw * 0.8f), Math.round(density * 420f));   // 平板最多 420dp 宽
  }

  private GradientDrawable fill(int color, float radius) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color); g.setCornerRadius(dpx(radius));
    return g;
  }
  private GradientDrawable field() {
    GradientDrawable g = new GradientDrawable();
    g.setColor(0xFFFFFFFF); g.setCornerRadius(dpi(42)); g.setStroke(dpi(3), C_STROKE);
    return g;
  }
  private GradientDrawable primaryBtnBg() {
    GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF4A7BEB, C_P2});
    g.setCornerRadius(dpi(44));
    return g;
  }
  private GradientDrawable ghostBtnBg() {
    GradientDrawable g = new GradientDrawable();
    g.setColor(0xFFFFFFFF); g.setCornerRadius(dpi(44)); g.setStroke(3, C_P1);
    return g;
  }
  private TextView txt(String t, float size, int color, boolean bold) {
    TextView tv = new TextView(this);
    tv.setText(t); tv.setTextSize(size); tv.setTextColor(color);
    if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
    return tv;
  }
  private TextView center(String t, float size, int color, boolean bold) {
    TextView tv = txt(t, size, color, bold);
    tv.setGravity(Gravity.CENTER);
    return tv;
  }
  private Button pill(String t, boolean primary) {
    Button b = new Button(this);
    b.setText(t); b.setAllCaps(false); b.setTextSize(16);
    b.setTypeface(Typeface.DEFAULT_BOLD);
    b.setTextColor(primary ? 0xFFFFFFFF : C_P1);
    b.setBackground(primary ? primaryBtnBg() : ghostBtnBg());
    b.setPadding(dpi(0), dpi(34), dpi(0), dpi(34));
    b.setStateListAnimator(null);
    return b;
  }
  private void gap(LinearLayout v, int px) {
    android.widget.Space sp = new android.widget.Space(this);
    v.addView(sp, new LinearLayout.LayoutParams(1, dpi(px)));
  }
  private LinearLayout.LayoutParams mp() {
    return new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
  }
  private void toast(String s) { runOnUiThread(() -> Toast.makeText(this, s, Toast.LENGTH_LONG).show()); }

  // ---------- 生命周期 ----------
  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    prefs = getSharedPreferences("cfg", MODE_PRIVATE);
    drawerW = dfltDrawerW();
    getWindow().setStatusBarColor(C_BG);
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

    root = new FrameLayout(this);
    buildPairing();
    buildWeb();
    setContentView(root);

    String base = prefs.getString("base", "");
    boolean paired = prefs.getBoolean("paired", false);
    String fb = (getIntent() != null) ? getIntent().getStringExtra("force_base") : null;
    if (fb != null && !fb.isEmpty()) { prefs.edit().putString("base", fb).putBoolean("paired", true).apply(); base = fb; paired = true; }
    String fp = (getIntent() != null) ? getIntent().getStringExtra("force_pairing") : null;
    if (base.isEmpty() || !paired || "1".equals(fp)) { showPairing(); }
    else {
      showWeb();
      web.loadUrl(base + "/taskwatch");
      probePairing(base);
    }
    handleIntent(getIntent());
  }
  @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handleIntent(i); }

  // ---------- 配对页 ----------
  private void buildPairing() {
    pairingScroll = new ScrollView(this);
    pairingScroll.setBackgroundColor(C_BG);
    pairingScroll.setFillViewport(true);

    pairing = new LinearLayout(this);
    pairing.setOrientation(LinearLayout.VERTICAL);
    pairing.setPadding(dpi(56), dpi(80), dpi(56), dpi(80));
    pairing.setVerticalScrollBarEnabled(false);

    ImageView logo = new ImageView(this);
    logo.setImageBitmap(android.graphics.BitmapFactory.decodeResource(getResources(), com.gong.dshviewer.R.drawable.ic_launcher));
    logo.setBackground(fill(0xFFFFFFFF, 52));
    logo.setPadding(dpi(34), dpi(34), dpi(34), dpi(34));
    logo.setElevation(14);
    LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(dpi(200), dpi(200));
    ll.gravity = Gravity.CENTER_HORIZONTAL;
    pairing.addView(logo, ll);
    gap(pairing, 40);
    pairing.addView(center("掌上 DSH", 30, C_DARK, true));
    gap(pairing, 10);
    pairing.addView(center("随时随地掌控你的 AI 工作站", 15, C_SUB, false));
    gap(pairing, 72);

    LinearLayout card = new LinearLayout(this);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setBackground(fill(C_CARD, 56));
    card.setPadding(dpi(48), dpi(52), dpi(48), dpi(52));
    card.setElevation(10);

    card.addView(txt("① 扫码配对", 18, C_DARK, true));
    gap(card, 16);
    Button scan = pill("扫描电脑上的配对二维码", true);
    scan.setOnClickListener(v -> startScan());
    card.addView(scan, mp());
    gap(card, 12);
    card.addView(txt("对准电脑屏幕上的二维码,识别到后自动配对(无需拍照)", 13, C_SUB, false));
    gap(card, 44);
    View divider = new View(this);
    divider.setBackground(fill(C_LINE, 2));
    card.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 3));
    gap(card, 40);
    card.addView(txt("② 手动配对", 18, C_DARK, true));
    gap(card, 18);
    card.addView(txt("服务器地址", 13, 0xFF5A6470, false));
    gap(card, 10);
    addrEdit = new EditText(this);
    addrEdit.setSingleLine(true);
    addrEdit.setText(LAN); addrEdit.setTextSize(15); addrEdit.setTextColor(C_DARK);
    addrEdit.setBackground(field());
    addrEdit.setPadding(dpi(34), dpi(30), dpi(34), dpi(30));
    card.addView(addrEdit, mp());
    gap(card, 22);
    card.addView(txt("配对码(6位,电脑配对页查看)", 13, 0xFF5A6470, false));
    gap(card, 10);
    codeEdit = new EditText(this);
    codeEdit.setSingleLine(true);
    codeEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
    codeEdit.setTextSize(15); codeEdit.setTextColor(C_DARK);
    codeEdit.setBackground(field());
    codeEdit.setPadding(dpi(34), dpi(30), dpi(34), dpi(30));
    card.addView(codeEdit, mp());
    gap(card, 34);
    Button manual = pill("使用地址和配对码进入", false);
    manual.setOnClickListener(v -> manualPair());
    card.addView(manual, mp());
    gap(card, 26);
    card.addView(txt("配对码在电脑上打开 127.0.0.1:3099/taskwatch/pair 查看", 13, C_FAINT, false));
    if (isTablet()) {
      float density = getResources().getDisplayMetrics().density;
      LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
          Math.min(getResources().getDisplayMetrics().widthPixels - dpi(112), Math.round(density * 460f)),
          ViewGroup.LayoutParams.WRAP_CONTENT);
      clp.gravity = Gravity.CENTER_HORIZONTAL;
      pairing.addView(card, clp);
    } else {
      pairing.addView(card, mp());
    }
    gap(pairing, 50);
    pairing.addView(center("由 dsh-in-hand-relay 提供服务 · 局域网/隧道自动适配", 12, C_FAINT, false));

    pairingScroll.addView(pairing, new ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    root.addView(pairingScroll, new ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
  }

  // ---------- 已配对: 全屏 Web + 悬浮球 + 侧边栏 ----------
  private void buildWeb() {
    webHost = new FrameLayout(this);
    web = new WebView(this);
    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    CookieManager cm = CookieManager.getInstance();
    cm.setAcceptCookie(true);
    cm.setAcceptThirdPartyCookies(web, true);
    web.setWebViewClient(new WebViewClient() {
      @Override public void onPageFinished(WebView v, String url) {
        android.util.Log.i("DSHVIEW", "页面加载完成: " + url + " | 存储的sid=" + prefs.getString("sid","") + " | base=" + prefs.getString("base",""));
        if (url != null && url.contains("/taskwatch")) prefs.edit().putLong("leaseAt", System.currentTimeMillis()).apply();
        if (pendingResume) {
          pendingResume = false;
          web.evaluateJavascript(
            "var b=document.getElementById('homeResume'); if(b) b.click();", null);
        }
      }
      @Override public void onReceivedHttpError(WebView v, WebResourceRequest req,
          android.webkit.WebResourceResponse resp) {
        android.util.Log.i("DSHVIEW", "HTTP错误: " + req.getUrl() + " 状态=" + resp.getStatusCode());
        if (!req.isForMainFrame()) return;
        String u = req.getUrl().toString();
        if (!u.contains("/taskwatch") || resp.getStatusCode() < 400) return;
        runOnUiThread(() -> {
          prefs.edit().putBoolean("paired", false).apply();
          toast("需要配对:请在电脑配对页取 6 位码后输入");
          closeDrawer();
          showPairing();
        });
      }
    });
    web.setWebChromeClient(new WebChromeClient() {
      @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb,
          FileChooserParams params) {
        if (fileCallback != null) fileCallback.onReceiveValue(null);
        fileCallback = cb;
        ensureMediaPermission(() -> { if (fileCallback == cb) openChooserFor(cb, params); });
        return true;
      }
    });
    webHost.addView(web, new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

    prog = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
    prog.getIndeterminateDrawable().setColorFilter(C_P1, android.graphics.PorterDuff.Mode.SRC_IN);
    webHost.addView(prog, new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

    buildDrawer();

    View fab = new FabView(this);
    fab.setElevation(0);
    FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(dpi(184), dpi(184), Gravity.TOP | Gravity.END);
    fp.setMargins(dpi(0), dpi(602), dpi(22), dpi(0));
    webHost.addView(fab, fp);
    fab.setAlpha(1f);
    // 可拖动 + 单击打开抽屉, 位置持久化
    fab.setOnTouchListener(new View.OnTouchListener() {
      float downX, downY, startX, startY;
      boolean moved;
      @Override public boolean onTouch(View v, android.view.MotionEvent e) {
        switch (e.getActionMasked()) {
          case android.view.MotionEvent.ACTION_DOWN:
            downX = e.getRawX(); downY = e.getRawY();
            startX = v.getX(); startY = v.getY();
            moved = false;
            return true;
          case android.view.MotionEvent.ACTION_MOVE: {
            float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
            if (Math.abs(dx) > 8 || Math.abs(dy) > 8) moved = true;
            v.setX(startX + dx); v.setY(startY + dy);
            return true;
          }
          case android.view.MotionEvent.ACTION_UP: {
            View parent = (View) v.getParent();
            float maxX = Math.max(0, parent.getWidth() - v.getWidth());
            float maxY = Math.max(0, parent.getHeight() - v.getHeight());
            float nx = Math.max(0, Math.min(v.getX(), maxX));
            float ny = Math.max(0, Math.min(v.getY(), maxY));
            v.setX(nx); v.setY(ny);
            prefs.edit().putInt("fabPosV", 4).putFloat("fabX", nx).putFloat("fabY", ny).apply();
            if (!moved) openDrawer();
            return true;
          }
          case android.view.MotionEvent.ACTION_CANCEL: {
            View parent = (View) v.getParent();
            float maxX = Math.max(0, parent.getWidth() - v.getWidth());
            float maxY = Math.max(0, parent.getHeight() - v.getHeight());
            v.setX(Math.max(0, Math.min(v.getX(), maxX)));
            v.setY(Math.max(0, Math.min(v.getY(), maxY)));
            return true;
          }
        }
        return false;
      }
    });
    root.addView(webHost, new ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    // 恢复上次拖动位置
    webHost.post(() -> {
      float sx = prefs.getFloat("fabX", -1f), sy = prefs.getFloat("fabY", -1f);
      if (prefs.getInt("fabPosV", 0) >= 4 && sx >= 0 && sy >= 0) {
        fab.setX(Math.min(sx, Math.max(0, webHost.getWidth() - fab.getWidth())));
        fab.setY(Math.min(sy, Math.max(0, webHost.getHeight() - fab.getHeight())));
      }
    });
  }

  // ---------- 侧边栏 ----------
  private void buildDrawer() {
    scrim = new View(this);
    scrim.setBackgroundColor(0x5C000000);
    scrim.setVisibility(View.GONE);
    scrim.setOnClickListener(v -> closeDrawer());
    webHost.addView(scrim, new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

    drawer = new LinearLayout(this);
    drawer.setOrientation(LinearLayout.VERTICAL);
    GradientDrawable dg = new GradientDrawable();
    dg.setColor(0xB8F6F7FA);           // 72% 半透明(毛玻璃主体)
    dg.setStroke(dpi(2), 0x8CFFFFFF);  // 白色玻璃边缘
    drawer.setBackground(dg);
    drawer.setElevation(24);
    drawer.setVisibility(View.GONE);

    // 头部: 图标 + 标题 + 关闭
    LinearLayout head = new LinearLayout(this);
    head.setOrientation(LinearLayout.HORIZONTAL);
    head.setGravity(Gravity.CENTER_VERTICAL);
    head.setPadding(dpi(36), dpi(28), dpi(28), dpi(12));

    ImageView icon = new ImageView(this);
    icon.setImageBitmap(android.graphics.BitmapFactory.decodeResource(getResources(), com.gong.dshviewer.R.drawable.ic_launcher));
    icon.setBackground(fill(0xE6FFFFFF, 26));
    icon.setPadding(dpi(14), dpi(14), dpi(14), dpi(14));
    icon.setElevation(4);
    head.addView(icon, new LinearLayout.LayoutParams(dpi(72), dpi(72)));

    LinearLayout titles = new LinearLayout(this);
    titles.setOrientation(LinearLayout.VERTICAL);
    titles.setPadding(dpi(18), dpi(0), dpi(0), dpi(0));
    titles.addView(txt("掌上 DSH", 18, C_DARK, true));
    titles.addView(txt("会话与设置", 11, C_SUB, false));
    head.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

    Button close = new Button(this);
    close.setText("✕");
    close.setTextColor(C_SUB);
    close.setTextSize(13);
    close.setAllCaps(false);
    close.setBackground(fill(0xCCFFFFFF, 99));
    close.setStateListAnimator(null);
    close.setPadding(dpi(0), dpi(0), dpi(0), dpi(0));
    close.setOnClickListener(v -> closeDrawer());
    head.addView(close, new LinearLayout.LayoutParams(dpi(68), dpi(68)));
    drawer.addView(head, mp());

    // 会话卡片(可滚动)
    drawer.addView(sectionLabel("会话"), mp());
    ScrollView sv = new ScrollView(this);
    sv.setVerticalScrollBarEnabled(false);
    drawerSessions = new LinearLayout(this);
    drawerSessions.setOrientation(LinearLayout.VERTICAL);
    drawerSessions.setBackground(fill(0xD9FFFFFF, 28));
    drawerSessions.setClipToOutline(true);
    drawerSessions.setElevation(3);
    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    slp.setMargins(dpi(32), dpi(0), dpi(32), dpi(0));
    sv.addView(drawerSessions, slp);
    drawer.addView(sv, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

    // 设置卡片
    drawer.addView(sectionLabel("设置"), mp());
    LinearLayout card = new LinearLayout(this);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setBackground(fill(0xD9FFFFFF, 28));
    card.setClipToOutline(true);
    card.setElevation(3);
    card.addView(drawerRow("⟳  刷新页面", C_DARK, v -> { closeDrawer(); web.reload(); }));
    card.addView(hairline());
    card.addView(drawerRow("⇄  切换线路 (局域网 / 隧道)", C_DARK, v -> {
      final String cur = prefs.getString("base", LAN);
      final String other = LAN.equals(cur) ? TUN : LAN;
      final String targetName = LAN.equals(other) ? "局域网 (192.168.1.2)" : "隧道 (10.8.0.2)";
      closeDrawer();
      new AlertDialog.Builder(this)
        .setTitle("切换线路")
        .setMessage("确定切换到「" + targetName + "」吗?\n\n该线路若还没配对过,需要重新配对一次。")
        .setNegativeButton("取消", null)
        .setPositiveButton("确定切换", (d, w) -> {
          prefs.edit().putString("base", other).apply();
          web.loadUrl(other + "/taskwatch");
          closeDrawer();
          toast("线路已切换");
        }).show();
    }));
    card.addView(hairline());
    card.addView(drawerRow("⏻  退出配对", 0xFFE5484D, v -> {
      closeDrawer();
      new AlertDialog.Builder(this)
        .setTitle("退出配对")
        .setMessage("退出后 App 将清除配对凭证,下次需要重新配对才能连接。\n\n在外部工作时仍可在电脑配对页取 6 位配对码重新配对。\n\n确定退出配对吗?")
        .setNegativeButton("取消", null)
        .setPositiveButton("确定退出", (d, w) -> {
          prefs.edit().putBoolean("paired", false).putString("base", "").apply();
          CookieManager.getInstance().removeAllCookies(null);
          CookieManager.getInstance().flush();
          closeDrawer();
          showPairing();
          toast("已取消配对");
        }).show();
    }));
    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    clp.setMargins(dpi(32), dpi(0), dpi(32), dpi(0));
    drawer.addView(card, clp);

    // 凭证有效期
    LinearLayout leaseCard = new LinearLayout(this);
    leaseCard.setOrientation(LinearLayout.VERTICAL);
    leaseCard.setBackground(fill(0xD9FFFFFF, 28));
    leaseCard.setClipToOutline(true);
    leaseCard.setElevation(3);
    leaseCard.setPadding(dpi(36), dpi(26), dpi(36), dpi(26));
    leaseCard.addView(txt("凭证有效期", 11, C_FAINT, true));
    leaseView = txt(leaseText(), 14, C_DARK, false);
    leaseView.setPadding(0, dpi(4), 0, 0);
    leaseCard.addView(leaseView);
    LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    llp.setMargins(dpi(32), dpi(14), dpi(32), 0);
    drawer.addView(leaseCard, llp);

    // 底部说明
    TextView foot = center("由 dsh-in-hand-relay 提供服务", 11, C_FAINT, false);
    foot.setPadding(dpi(0), dpi(20), dpi(0), dpi(24));
    drawer.addView(foot, mp());

    drawer.post(() -> { drawerW = drawer.getWidth() > 0 ? drawer.getWidth() : dfltDrawerW(); drawer.setTranslationX(drawerW); });
    FrameLayout.LayoutParams dp = new FrameLayout.LayoutParams(drawerW, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END);
    webHost.addView(drawer, dp);
  }

  private TextView sectionLabel(String t) {
    TextView tv = txt(t, 11, C_FAINT, true);
    tv.setPadding(dpi(40), dpi(20), dpi(40), dpi(8));
    return tv;
  }
  private View hairline() {
    View v = new View(this);
    v.setBackgroundColor(0x1416233F);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, 2);
    lp.setMargins(dpi(36), dpi(0), dpi(0), dpi(0));
    v.setLayoutParams(lp);
    return v;
  }
  private LinearLayout drawerRow(String t, int color, View.OnClickListener onClick) {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dpi(36), dpi(28), dpi(36), dpi(28));
    row.addView(txt(t, 14, color, false));
    row.setOnClickListener(onClick);
    return row;
  }
  private LinearLayout sessionRow(String title, boolean running, String sub, String id) {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dpi(36), dpi(20), dpi(36), dpi(20));

    View dot = new View(this);
    dot.setBackground(fill(running ? C_P1 : 0xFFD5DBE4, 99));
    row.addView(dot, new LinearLayout.LayoutParams(dpi(14), dpi(14)));

    LinearLayout texts = new LinearLayout(this);
    texts.setOrientation(LinearLayout.VERTICAL);
    texts.setPadding(dpi(18), dpi(0), dpi(0), dpi(0));
    TextView t1 = txt(title, 14, running ? C_P1 : C_DARK, running);
    t1.setSingleLine(true);
    t1.setEllipsize(android.text.TextUtils.TruncateAt.END);
    texts.addView(t1);
    if (!sub.isEmpty()) {
      texts.addView(txt(sub, 11, running ? C_P1 : C_FAINT, false));
    }
    row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

    row.addView(txt("›", 18, 0xFFC3C9D4, false));
    row.setOnClickListener(v -> {
      String js = "try{ if(typeof openSession==='function'){ openSession(" +
          org.json.JSONObject.quote(id) + "); } else if(typeof selectSession==='function'){ selectSession(" +
          org.json.JSONObject.quote(id) + "); } }catch(e){}";
      web.evaluateJavascript(js, null);
      closeDrawer();
    });
    return row;
  }

  /** 凭证剩余天数(400 天有效期, 每次使用滑动续期) */
  private String leaseText() {
    long at = prefs.getLong("leaseAt", 0);
    if (at <= 0) return "配对后自动记录(使用中自动续期)";
    long days = COOKIE_DAYS - (System.currentTimeMillis() - at) / 86400000L;
    if (days <= 0) return "已过期,需要重新配对";
    return "还剩约 " + days + " 天 · 到期需重新配对(使用中自动续期)";
  }

  /** 毛玻璃: 抽屉打开时模糊背后的 WebView (Android 12+ RenderEffect) */
  private void setWebBlur(boolean on) {
    if (android.os.Build.VERSION.SDK_INT >= 31) {
      try {
        if (on) {
          web.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(
              30f, 30f, android.graphics.Shader.TileMode.CLAMP));
        } else {
          web.setRenderEffect(null);
        }
      } catch (Exception e) { /* 个别 WebView 不支持则退化为普通半透明 */ }
    }
  }

  private void openDrawer() {
    populateDrawerSessions();
    if (leaseView != null) leaseView.setText(leaseText());
    if (drawerW <= 0) drawerW = dfltDrawerW();
    drawer.setVisibility(View.VISIBLE);
    drawer.setTranslationX(drawerW);
    scrim.setVisibility(View.VISIBLE);
    setWebBlur(true);
    drawer.animate().translationX(0).setDuration(220).start();
    drawerOpen = true;
  }
  private void closeDrawer() {
    drawerOpen = false;
    int w = drawerW > 0 ? drawerW : dfltDrawerW();
    drawer.animate().translationX(w).setDuration(200)
      .withEndAction(() -> {
        drawer.setVisibility(View.GONE);
        scrim.setVisibility(View.GONE);
        setWebBlur(false);
      })
      .start();
  }

  private void populateDrawerSessions() {
    final String base = prefs.getString("base", LAN);
    final String cookie = authCookie();
    sessLoading = true;
    sessCache = null;
    sessShown = 0;
    sessTitleCache = new JSONObject();
    runOnUiThread(() -> {
      drawerSessions.removeAllViews();
      sessMoreView = null;
      TextView loading = txt("加载中...", 12, C_FAINT, false);
      loading.setPadding(dpi(36), dpi(18), dpi(36), dpi(18));
      drawerSessions.addView(loading);
    });
    new Thread(() -> {
      try {
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/taskwatch/chat/sessions").openConnection();
        c.setRequestProperty("Cookie", cookie);
        c.setConnectTimeout(6000); c.setReadTimeout(8000);
        BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(); String l;
        while ((l = r.readLine()) != null) sb.append(l);
        r.close();
        sessCache = new JSONObject(sb.toString()).getJSONArray("sessions");
      } catch (Exception e) {
        sessCache = null;
        runOnUiThread(() -> {
          drawerSessions.removeAllViews();
          TextView err = txt("获取会话列表失败", 12, C_FAINT, false);
          err.setPadding(dpi(36), dpi(18), dpi(36), dpi(18));
          drawerSessions.addView(err);
          sessLoading = false;
        });
        return;
      }
      loadSessionPage(base, cookie, true);
    }).start();
  }

  /** 底部"加载更多": 再取下一页 6 个追加 */
  private void loadMoreSessions() {
    if (sessLoading || sessCache == null) return;
    if (sessShown >= sessCache.length()) return;
    sessLoading = true;
    loadSessionPage(prefs.getString("base", LAN), authCookie(), false);
  }

  /** 取下一页(最多 SESS_PAGE 个): 只为这一页缺标题的会话补 titles(一次请求), 追加进列表 */
  private void loadSessionPage(final String base, final String cookie, final boolean first) {
    new Thread(() -> {
      ArrayList<String[]> rows = new ArrayList<>();
      int total = 0, start = sessShown, end = start;
      try {
        total = sessCache != null ? sessCache.length() : 0;
        end = Math.min(start + SESS_PAGE, total);
        // 1) 本页缺标题的 id (≤6 个, 一次 titles 请求)
        StringBuilder missing = new StringBuilder();
        for (int i = start; i < end; i++) {
          JSONObject o = sessCache.getJSONObject(i);
          String id = o.getString("id");
          if (o.optString("title", "").isEmpty() && sessTitleCache.optString(id, "").isEmpty()) {
            if (missing.length() > 0) missing.append(',');
            missing.append(id);
          }
        }
        if (missing.length() > 0) {
          try {
            HttpURLConnection tc = (HttpURLConnection) new URL(
                base + "/taskwatch/chat/titles?ids=" + android.net.Uri.encode(missing.toString())).openConnection();
            tc.setRequestProperty("Cookie", cookie);
            tc.setConnectTimeout(8000); tc.setReadTimeout(12000);
            BufferedReader tr = new BufferedReader(new InputStreamReader(tc.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder tsb = new StringBuilder(); String tl;
            while ((tl = tr.readLine()) != null) tsb.append(tl);
            tr.close();
            JSONObject tjo = new JSONObject(tsb.toString()).optJSONObject("titles");
            if (tjo != null) {
              java.util.Iterator<String> it = tjo.keys();
              while (it.hasNext()) { String k = it.next(); sessTitleCache.put(k, tjo.optString(k, "")); }
            }
          } catch (Exception te) {
            // 标题补全失败不阻塞这一页
          }
        }
        // 2) 组装这一页的行
        for (int i = start; i < end; i++) {
          JSONObject o = sessCache.getJSONObject(i);
          String id = o.getString("id");
          String t = o.optString("title", "");
          if (t.isEmpty()) t = sessTitleCache.optString(id, "");
          if (t.isEmpty()) t = o.optString("fallback", "");
          if (t.isEmpty()) t = "(无标题)";
          boolean run = o.optBoolean("running", false);
          long up = o.optLong("updatedAt", 0);
          String ts = up > 0 ? new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
              .format(new java.util.Date(up)) : "";
          rows.add(new String[]{t, run ? "运行中" : ts, run ? "1" : "0", id});
        }
      } catch (Exception e) {
        rows.add(new String[]{"获取会话列表失败", "", "0", ""});
      }
      final int totalF = total, endF = end;
      runOnUiThread(() -> {
        if (first) drawerSessions.removeAllViews();
        if (sessMoreView != null) { drawerSessions.removeView(sessMoreView); sessMoreView = null; }
        for (String[] r : rows) {
          if (drawerSessions.getChildCount() > 0) drawerSessions.addView(hairline());
          LinearLayout row = sessionRow(r[0], "1".equals(r[2]), r[1], r[3]);
          drawerSessions.addView(row, mp());
        }
        sessShown = endF;
        if (sessShown < totalF) {
          if (drawerSessions.getChildCount() > 0) drawerSessions.addView(hairline());
          TextView more = center("加载更多 (还有 " + (totalF - sessShown) + " 个)", 12, C_P1, false);
          more.setPadding(dpi(0), dpi(20), dpi(0), dpi(20));
          more.setOnClickListener(v -> loadMoreSessions());
          sessMoreView = more;
          drawerSessions.addView(more, mp());
        }
        sessLoading = false;
      });
    }).start();
  }

  // ---------- 配对逻辑 ----------
  private String normBase(String s) {
    if (s == null) return "";
    s = s.trim();
    if (s.isEmpty()) return "";
    if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://" + s;
    while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
    return s;
  }
  private String currentBase() { return prefs.getString("base", LAN); }

  private void startScan() {
    if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
      requestPermissions(new String[]{Manifest.permission.CAMERA}, 8);
      return;
    }
    // 应用内扫码: 对准二维码, 识别到立刻自动进入配对(无需拍照)
    startActivityForResult(new Intent(this, ScanActivity.class), 7);
  }

  /** 从照片里识别二维码 */
  private String decodeQrFromUri(Uri uri) {
    try {
      BitmapFactory.Options o = new BitmapFactory.Options();
      o.inJustDecodeBounds = true;
      InputStream in = getContentResolver().openInputStream(uri);
      BitmapFactory.decodeStream(in, null, o);
      in.close();
      int sample = 1;
      while (Math.max(o.outWidth, o.outHeight) / sample > 2400) sample *= 2;
      BitmapFactory.Options o2 = new BitmapFactory.Options();
      o2.inSampleSize = sample;
      in = getContentResolver().openInputStream(uri);
      Bitmap bmp = BitmapFactory.decodeStream(in, null, o2);
      in.close();
      if (bmp == null) return null;
      int bw = bmp.getWidth(), bh = bmp.getHeight();
      int[] pixels = new int[bw * bh];
      bmp.getPixels(pixels, 0, bw, 0, 0, bw, bh);
      bmp.recycle();
      com.google.zxing.BinaryBitmap bb = new com.google.zxing.BinaryBitmap(
          new com.google.zxing.common.HybridBinarizer(
              new com.google.zxing.RGBLuminanceSource(bw, bh, pixels)));
      com.google.zxing.Result r = new com.google.zxing.MultiFormatReader().decode(bb);
      return r.getText();
    } catch (Exception e) { return null; }
  }
  /** 请求媒体权限(读取本机相册图片), 拿到后继续后续动作 */
  private void ensureMediaPermission(Runnable then) {
    String perm = android.os.Build.VERSION.SDK_INT >= 33
        ? "android.permission.READ_MEDIA_IMAGES" : Manifest.permission.READ_EXTERNAL_STORAGE;
    if (checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED) { then.run(); return; }
    mediaPermThen = then;
    requestPermissions(new String[]{perm}, REQ_PERM_MEDIA);
  }

  /** 按页面 file input 的参数打开系统相机或文件选择器 */
  private void openChooserFor(ValueCallback<Uri[]> cb, WebChromeClient.FileChooserParams params) {
    cameraUri = null;
    boolean capture = params.isCaptureEnabled();
    String[] accept = params.getAcceptTypes();
    boolean multiple = params.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE;
    if (capture) {
      Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
      try {
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.Images.Media.DISPLAY_NAME, "dsh_" + System.currentTimeMillis() + ".jpg");
        cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        cameraUri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
        if (cameraUri != null) cam.putExtra(MediaStore.EXTRA_OUTPUT, cameraUri);
      } catch (Exception e) { cameraUri = null; }
      if (cam.resolveActivity(getPackageManager()) != null) {
        try { startActivityForResult(cam, REQ_FILE); return; }
        catch (Exception e) { /* fall through to picker */ }
      }
    }
    // 图片类选择: 用系统相册(可显示截图/全部相册), 系统照片选择器会隐藏部分图片
    boolean imageOnly = false;
    if (accept != null && accept.length > 0 && accept[0] != null && !accept[0].isEmpty()) {
      imageOnly = accept[0].contains("image/");
    }
    if (imageOnly) {
      Intent g = new Intent(Intent.ACTION_PICK);
      g.setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*");
      if (multiple) g.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
      try { startActivityForResult(g, REQ_FILE); return; }
      catch (Exception e) { /* 回退到通用选择器 */ }
    }
    Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
    pick.addCategory(Intent.CATEGORY_OPENABLE);
    String type = "*/*";
    if (accept != null && accept.length > 0 && accept[0] != null && !accept[0].isEmpty()) {
      if (accept[0].contains(",")) {
        String[] types = accept[0].split(",");
        for (int i = 0; i < types.length; i++) types[i] = types[i].trim();
        pick.putExtra(Intent.EXTRA_MIME_TYPES, types);
      } else {
        type = accept[0];
      }
    }
    pick.setType(type);
    if (multiple) pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
    try { startActivityForResult(pick, REQ_FILE); }
    catch (Exception e) { fileCallback = null; cb.onReceiveValue(null); }
  }

  @Override public void onRequestPermissionsResult(int rc, String[] p, int[] g) {
    if (rc == 8 && g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) {
      startActivityForResult(new Intent(this, ScanActivity.class), 7);
      return;
    }
    if (rc == REQ_PERM_MEDIA) {
      Runnable r = mediaPermThen;
      mediaPermThen = null;
      if (r != null) r.run();
    }
  }
  @Override protected void onActivityResult(int rc, int res, Intent data) {
    super.onActivityResult(rc, res, data);
    if (rc == REQ_SCAN_SHOT) {
      if (res == RESULT_OK && scanUri != null) {
        String text = decodeQrFromUri(scanUri);
        if (text != null && text.startsWith("http")) claimTicketFlow(text);
        else if (text != null) toast("二维码内容不是配对链接: " + text);
        else toast("没识别到二维码,请再拍一次(对准电脑屏幕上的二维码,保持清晰)");
      }
      scanUri = null;
      return;
    }
    if (rc == REQ_FILE) {
      Uri[] results = null;
      if (res == RESULT_OK) {
        if (data != null && data.getClipData() != null) {
          int n = data.getClipData().getItemCount();
          results = new Uri[n];
          for (int i = 0; i < n; i++) results[i] = data.getClipData().getItemAt(i).getUri();
        } else if (data != null && data.getData() != null) {
          results = new Uri[]{ data.getData() };
        } else if (cameraUri != null) {
          results = new Uri[]{ cameraUri };
        }
      }
      if (fileCallback != null) { fileCallback.onReceiveValue(results); fileCallback = null; }
      cameraUri = null;
      return;
    }
    if (rc == 7 && res == RESULT_OK && data != null) {
      String url = data.getStringExtra(ScanActivity.EXTRA_RESULT);
      if (url != null && url.startsWith("http")) claimTicketFlow(url);
    }
  }
  /** 扫码后: App 自己用 HTTP 兑换一次性链接(不依赖 WebView 加载), 过期给明确提示 */
  private void claimTicketFlow(String url) {
    final String fUrl = url;
    String b = url;
    int i = url.indexOf('/', 8);
    if (i > 0) b = url.substring(0, i);
    final String fBase = b;
    toast("正在兑换配对凭证...");
    new Thread(() -> {
      try {
        HttpURLConnection c = (HttpURLConnection) new URL(fUrl).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(8000); c.setReadTimeout(8000);
        int rc = c.getResponseCode();
        if (rc == 401 || rc == 400 || rc == 404) {
          runOnUiThread(() -> {
            toast("配对链接已过期或已被使用,请在电脑上刷新二维码后重新扫码");
            showPairing();
          });
          return;
        }
        String sc = c.getHeaderField("Set-Cookie");
        String loc = c.getHeaderField("Location");
        if (sc != null) {
          String pair = sc.split(";")[0].trim();
          CookieManager.getInstance().setCookie(fBase + "/", pair);
          CookieManager.getInstance().flush();
        }
        runOnUiThread(() -> {
          prefs.edit().putBoolean("paired", true).putString("base", fBase).putLong("leaseAt", System.currentTimeMillis()).apply();
          showWeb();
          web.loadUrl((loc != null && loc.startsWith("/")) ? fBase + loc : fBase + "/taskwatch");
          toast("配对成功");
        });
      } catch (Exception e) {
        runOnUiThread(() -> {
          toast("兑换请求失败: " + e.getClass().getSimpleName());
          showPairing();
        });
      }
    }).start();
  }

  private void finishPairWithUrl(String url) {
    String base = url;
    int i = url.indexOf('/', 8);
    if (i > 0) base = url.substring(0, i);
    prefs.edit().putBoolean("paired", true).putString("base", base).putLong("leaseAt", System.currentTimeMillis()).apply();
    showWeb();
    web.loadUrl(url);
    toast("配对成功");
  }
  private void manualPair() {
    final String base = normBase(addrEdit.getText().toString());
    final String code = codeEdit.getText().toString().trim();
    if (base.isEmpty()) { toast("请输入服务器地址"); return; }
    if (code.length() != 6) { toast("请输入 6 位配对码(电脑配对页查看)"); return; }
    new Thread(() -> {
      try {
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/taskwatch/pair/claim").openConnection();
        c.setRequestMethod("POST");
        c.setRequestProperty("Content-Type", "application/json");
        c.setDoOutput(true); c.setConnectTimeout(6000); c.setReadTimeout(8000);
        c.getOutputStream().write(("{\"code\":\"" + code + "\"}").getBytes(StandardCharsets.UTF_8));
        int rc = c.getResponseCode();
        if (rc != 200) { toast("配对失败(码不对或已过期)"); return; }
        String sc = c.getHeaderField("Set-Cookie");
        if (sc != null) {
          CookieManager.getInstance().setCookie(base + "/", sc.split(";")[0].trim());
          CookieManager.getInstance().flush();
        }
        runOnUiThread(() -> {
          prefs.edit().putBoolean("paired", true).putString("base", base).putLong("leaseAt", System.currentTimeMillis()).apply();
          showWeb();
          web.loadUrl(base + "/taskwatch");
          toast("配对成功");
        });
      } catch (Exception e) {
        toast("配对请求失败: " + e.getClass().getSimpleName());
      }
    }).start();
  }

  private String authCookie() {
    CookieManager cm = CookieManager.getInstance();
    String c = cm.getCookie(currentBase() + "/taskwatch");
    return c == null ? "" : c;
  }

  /** 用 HttpURLConnection 直接探测配对凭证是否有效(不依赖 WebView 回调) */
  private void probePairing(String base) {
    new Thread(() -> {
      try {
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/taskwatch").openConnection();
        c.setRequestProperty("Cookie", authCookie());
        c.setConnectTimeout(8000); c.setReadTimeout(8000);
        int rc = c.getResponseCode();
        if (rc == 200) prefs.edit().putLong("leaseAt", System.currentTimeMillis()).apply();
        if (rc == 401 || rc == 403) {
          runOnUiThread(() -> {
            prefs.edit().putBoolean("paired", false).apply();
            if (webHost.getVisibility() == View.VISIBLE) {
              toast("需要配对:请在电脑配对页取 6 位码后输入");
              showPairing();
            }
          });
        }
      } catch (Exception e) {
        // 网络失败:保持现状,不切换
      }
    }).start();
  }

  private void showPairing() { pairingScroll.setVisibility(View.VISIBLE); webHost.setVisibility(View.GONE); }
  private void showWeb() {
    pairingScroll.setVisibility(View.GONE);
    webHost.setVisibility(View.VISIBLE);
    if (!prefs.getBoolean("askedMediaPerm", false)) {
      String perm = android.os.Build.VERSION.SDK_INT >= 33
          ? "android.permission.READ_MEDIA_IMAGES" : Manifest.permission.READ_EXTERNAL_STORAGE;
      if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
        prefs.edit().putBoolean("askedMediaPerm", true).apply();
        ensureMediaPermission(() -> {});
      }
    }
  }

  private void handleIntent(Intent i) {
    if (i == null || i.getData() == null) return;
    String url = i.getData().toString();
    String base = url; int idx = url.indexOf('/', 8);
    if (idx > 0) base = url.substring(0, idx);
    prefs.edit().putBoolean("paired", true).putString("base", base).putLong("leaseAt", System.currentTimeMillis()).apply();
    showWeb();
    web.loadUrl(url);
  }

  /** 悬浮球: 玻璃拟态(60% 半透明白 + 白描边 + 下方柔和投影) + 带点列表图标 */
  static class FabView extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path shadePath = new android.graphics.Path();

    FabView(android.content.Context c) { super(c); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
      super.onSizeChanged(w, h, ow, oh);
      fill.setColor(0x99FFFFFF);          // 60% 半透明白
      fill.setStyle(Paint.Style.FILL);
      ring.setStyle(Paint.Style.STROKE);
      ring.setStrokeWidth(4f);
      ring.setColor(0xF2FFFFFF);
      bar.setColor(0xFF16233F);
      bar.setStyle(Paint.Style.FILL);
    }

    @Override protected void onDraw(Canvas c) {
      float w = getWidth(), h = getHeight();
      float m = w * (18f / 184f);                 // 四周为阴影预留的边距
      float r = Math.min(w, h) / 2f - m;          // 球半径
      float cx = w / 2f, cy = h / 2f;

      // 下方柔和投影: 只画球外的环带, 不压球面
      float sy = cy + r * 0.17f;
      shade.setShader(new RadialGradient(cx, sy, r * 0.99f,
          new int[]{0x2B101828, 0x2B101828, 0x00101828},
          new float[]{0f, 0.82f, 1f}, Shader.TileMode.CLAMP));
      shadePath.reset();
      shadePath.setFillType(android.graphics.Path.FillType.EVEN_ODD);
      shadePath.addCircle(cx, sy, r * 0.99f, android.graphics.Path.Direction.CW);
      shadePath.addCircle(cx, cy, r - 1f, android.graphics.Path.Direction.CCW);
      c.drawPath(shadePath, shade);

      c.drawCircle(cx, cy, r - 2, fill);
      c.drawCircle(cx, cy, r - 5, ring);
      // 带点列表图标: 三点 + 三条圆角横线
      for (int i = -1; i <= 1; i++) {
        float y = cy + i * r * 0.30f;
        c.drawCircle(cx - r * 0.40f, y, r * 0.075f, bar);
        c.drawRoundRect(new RectF(cx - r * 0.22f, y - r * 0.065f, cx + r * 0.42f, y + r * 0.065f),
            r * 0.065f, r * 0.065f, bar);
      }
    }
  }

}
