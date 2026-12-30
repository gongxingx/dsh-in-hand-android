package com.gong.dshviewer;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.Image;
import android.graphics.ImageFormat;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Size;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** 全屏相机扫码: Camera2 预览 + YUV 亮度帧 + ZXing 解码, 返回二维码文本 */
public class ScanActivity extends Activity {
  public static final String EXTRA_RESULT = "result";
  private static final int REQ_CAM = 9;

  private FrameLayout lay;
  private SurfaceView preview;
  private TextView status;
  private CameraManager camMgr;
  private String camId;
  private CameraDevice cam;
  private CameraCaptureSession session;
  private ImageReader reader;
  private HandlerThread bgThread;
  private Handler bg;
  private final MultiFormatReader mfr = new MultiFormatReader();
  private final AtomicBoolean busy = new AtomicBoolean(false);
  private final AtomicBoolean done = new AtomicBoolean(false);
  private int frames = 0;
  private boolean permissionOk = false;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    bgThread = new HandlerThread("scan");
    bgThread.start();
    bg = new Handler(bgThread.getLooper());
    Map<DecodeHintType,Object> hints = new EnumMap<>(DecodeHintType.class);
    hints.put(DecodeHintType.POSSIBLE_FORMATS, Arrays.asList(BarcodeFormat.QR_CODE));
    hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
    mfr.setHints(hints);

    lay = new FrameLayout(this);
    lay.setBackgroundColor(0xFF101418);
    preview = new SurfaceView(this);
    lay.addView(preview, new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    View reticle = new View(this);
    GradientDrawable gd = new GradientDrawable();
    gd.setColor(0x00000000);
    gd.setStroke(6, 0xFF3E6FD9);
    reticle.setBackground(gd);
    FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(560, 560, Gravity.CENTER);
    rp.setMargins(0, 200, 0, 0);
    lay.addView(reticle, rp);
    status = new TextView(this);
    status.setTextColor(0xFFFFFF00);
    status.setTextSize(16);
    status.setPadding(24, 40, 24, 0);
    status.setText("正在启动相机...");
    lay.addView(status, new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    setContentView(lay);

    preview.getHolder().addCallback(new SurfaceHolder.Callback() {
      @Override public void surfaceCreated(SurfaceHolder h) { maybeStart(); }
      @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int ht) {}
      @Override public void surfaceDestroyed(SurfaceHolder h) {}
    });

    if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
      permissionOk = true;
      maybeStart();
    } else {
      requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAM);
    }
  }

  private void maybeStart() {
    if (permissionOk && preview.getHolder().getSurface() != null
        && preview.getHolder().getSurface().isValid() && cam == null) {
      status.setText("正在打开相机...");
      try { openCamera(); } catch (Exception e) {
        status.setText("相机打开失败: " + e.getMessage());
      }
    }
  }

  @Override public void onRequestPermissionsResult(int rc, String[] p, int[] g) {
    if (rc == REQ_CAM && g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) {
      permissionOk = true;
      maybeStart();
    } else {
      status.setText("需要相机权限才能扫码");
    }
  }

  private void openCamera() throws Exception {
    camMgr = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
    for (String id : camMgr.getCameraIdList()) {
      Integer f = camMgr.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
      if (f != null && f == CameraCharacteristics.LENS_FACING_BACK) { camId = id; break; }
    }
    if (camId == null && camMgr.getCameraIdList().length > 0) camId = camMgr.getCameraIdList()[0];
    if (camId == null) { status.setText("无相机"); return; }
    // 诊断: 打印所有相机(焦距/朝向), 便于确认主摄
    try { android.util.Log.i("DSHCAM", "ids=" + java.util.Arrays.toString(camMgr.getCameraIdList())); } catch (Exception e) {}
    for (String cid : camMgr.getCameraIdList()) {
      try {
        CameraCharacteristics cc = camMgr.getCameraCharacteristics(cid);
        android.util.Log.i("DSHCAM", "id=" + cid + " facing=" + cc.get(CameraCharacteristics.LENS_FACING)
            + " focal=" + java.util.Arrays.toString(cc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS))
            + " dcModes=" + java.util.Arrays.toString(cc.get(CameraCharacteristics.DISTORTION_CORRECTION_AVAILABLE_MODES)));
      } catch (Exception e) {}
    }
    CameraCharacteristics ch = camMgr.getCameraCharacteristics(camId);
    // 畸变校正: 系统相机默认做镜头畸变校正, 第三方 App 默认 OFF(画面像凸透镜)
    int[] dcTmp = null;
    try { dcTmp = ch.get(CameraCharacteristics.DISTORTION_CORRECTION_AVAILABLE_MODES); } catch (Exception e) {}
    final int[] dcModes = dcTmp;
    // 预览: 选传感器原生 4:3 画幅 + 等比 letterbox(避免被拉伸成 9:20 变形)
    Size psize = null;
    Size[] psz = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        .getOutputSizes(SurfaceHolder.class);
    for (Size sz : psz) {
      if (sz.getHeight() > 0
          && Math.abs((long) sz.getWidth() * 3 - (long) sz.getHeight() * 4) < 8
          && sz.getWidth() <= 1600) {
        if (psize == null || sz.getWidth() > psize.getWidth()) psize = sz;
      }
    }
    if (psize == null) psize = psz[0];
    preview.getHolder().setFixedSize(psize.getWidth(), psize.getHeight());
    android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
    int sw = dm.widthPixels, sh2 = dm.heightPixels;
    // 4:3 居中, 等比显示(上下黑边), 绝不裁切/拉伸
    int dw = sw, dh = (int) ((long) sw * 4 / 3);
    if (dh > sh2) { dh = sh2; dw = (int) ((long) sh2 * 3 / 4); }
    preview.setLayoutParams(new FrameLayout.LayoutParams(dw, dh, Gravity.CENTER));
    Size[] sizes = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        .getOutputSizes(ImageFormat.YUV_420_888);
    Size best = sizes[0];
    for (Size sz : sizes) {
      if (sz.getWidth() >= 640 && sz.getWidth() <= 1280) { best = sz; break; }
    }
    reader = ImageReader.newInstance(best.getWidth(), best.getHeight(), ImageFormat.YUV_420_888, 2);
    reader.setOnImageAvailableListener(r -> onFrame(), bg);
    camMgr.openCamera(camId, new CameraDevice.StateCallback() {
      @Override public void onOpened(CameraDevice c) {
        cam = c;
        runOnUiThread(() -> status.setText("对准电脑屏幕上的二维码"));
        try {
          cam.createCaptureSession(Arrays.asList(
              preview.getHolder().getSurface(), reader.getSurface()),
            new CameraCaptureSession.StateCallback() {
              @Override public void onConfigured(CameraCaptureSession s) {
                session = s;
                try {
                  CaptureRequest.Builder rb =
                      cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                  rb.addTarget(preview.getHolder().getSurface());
                  rb.addTarget(reader.getSurface());
                  rb.set(CaptureRequest.CONTROL_AF_MODE,
                      CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                  rb.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
                  // 启用镜头畸变校正(消除凸透镜感)
                  if (dcModes != null) {
                    int best = android.hardware.camera2.CameraMetadata.DISTORTION_CORRECTION_MODE_OFF;
                    for (int m : dcModes) {
                      if (m == android.hardware.camera2.CameraMetadata.DISTORTION_CORRECTION_MODE_HIGH_QUALITY) best = m;
                      else if (m == android.hardware.camera2.CameraMetadata.DISTORTION_CORRECTION_MODE_FAST
                          && best != android.hardware.camera2.CameraMetadata.DISTORTION_CORRECTION_MODE_HIGH_QUALITY) best = m;
                    }
                    if (best != android.hardware.camera2.CameraMetadata.DISTORTION_CORRECTION_MODE_OFF)
                      rb.set(CaptureRequest.DISTORTION_CORRECTION_MODE, best);
                  }
                  s.setRepeatingRequest(rb.build(), null, bg);
                } catch (Exception e) {
                  runOnUiThread(() -> status.setText("预览失败: " + e.getMessage()));
                }
              }
              @Override public void onConfigureFailed(CameraCaptureSession s) {
                runOnUiThread(() -> status.setText("会话配置失败"));
              }
            }, bg);
        } catch (Exception e) {
          runOnUiThread(() -> status.setText("会话创建失败: " + e.getMessage()));
        }
      }
      @Override public void onDisconnected(CameraDevice c) { c.close(); }
      @Override public void onError(CameraDevice c, int error) {
        c.close();
        runOnUiThread(() -> status.setText("相机错误 " + error));
      }
    }, bg);
  }

  private void onFrame() {
    if (done.get()) return;
    Image img = null;
    try {
      img = reader.acquireLatestImage();
      if (img == null) return;
      if (!busy.compareAndSet(false, true)) { img.close(); return; }
      frames++;
      if (frames % 3 != 1) { img.close(); busy.set(false); return; }
      int width = img.getWidth(), height = img.getHeight();
      Image.Plane p = img.getPlanes()[0];
      ByteBuffer buf = p.getBuffer();
      int stride = p.getRowStride();
      byte[] data = new byte[buf.remaining()];
      buf.get(data);
      img.close(); img = null;
      if (data.length < stride * height) {
        byte[] pad = new byte[stride * height];
        System.arraycopy(data, 0, pad, 0, data.length);
        data = pad;
      }
      PlanarYUVLuminanceSource src = new PlanarYUVLuminanceSource(
          data, stride, height, 0, 0, width, height, false);
      Result res;
      try {
        res = mfr.decodeWithState(new BinaryBitmap(new HybridBinarizer(src)));
      } catch (com.google.zxing.NotFoundException nf) {
        busy.set(false); return;
      }
      done.set(true);
      final String text = res.getText();
      runOnUiThread(() -> {
        status.setText("识别成功");
        Intent i = new Intent();
        i.putExtra(EXTRA_RESULT, text);
        setResult(RESULT_OK, i);
        finish();
      });
    } catch (Exception e) {
      if (img != null) { try { img.close(); } catch (Exception ig) {} }
      busy.set(false);
    }
  }

  @Override protected void onDestroy() {
    super.onDestroy();
    done.set(true);
    if (session != null) { try { session.close(); } catch (Exception e) {} }
    if (cam != null) { try { cam.close(); } catch (Exception e) {} }
    if (reader != null) { try { reader.close(); } catch (Exception e) {} }
    if (bgThread != null) bgThread.quitSafely();
  }
}
