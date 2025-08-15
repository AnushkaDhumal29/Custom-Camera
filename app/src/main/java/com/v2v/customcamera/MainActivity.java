// MainActivity.java
package com.v2v.customcamera;

import android.Manifest;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.provider.MediaStore;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.video.*;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;

import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final int REQUEST_CODE_PERMISSIONS = 101;
    private static final String[] REQUIRED_PERMISSIONS = {
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO
    };

    private PreviewView previewView;
    private ImageButton flashBtn, captureBtn, switchBtn, timerBtn;
    private ImageView imageBtn;
    private TextView videoBtn, photoBtn, timerCountdown, recordingIndicator, hdrMode;
    private SeekBar zoomSeekBar;

    private Camera camera;
    private ImageCapture imageCapture;
    private Recorder recorder;
    private VideoCapture<Recorder> videoCapture;
    private Recording activeRecording;

    private boolean isFront = false;
    private int flashState = 0;
    private boolean isRecording = false;
    private int timerSeconds = 0;
    private boolean isVideoMode = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        previewView = findViewById(R.id.previewView);
        flashBtn = findViewById(R.id.flashbtn);
        captureBtn = findViewById(R.id.captureBtn);
        switchBtn = findViewById(R.id.switchBtn);
        imageBtn = findViewById(R.id.imagebtn);
        videoBtn = findViewById(R.id.btnvideo);
        photoBtn = findViewById(R.id.btnphoto);
        timerBtn = findViewById(R.id.timerBtn);
        timerCountdown = findViewById(R.id.timercountdown);
        recordingIndicator = findViewById(R.id.recordingIndicator);
        hdrMode = findViewById(R.id.hdrmode);

        zoomSeekBar = findViewById(R.id.zoomseekBar);

        if (allPermissionsGranted()) startCamera();
        else ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, REQUEST_CODE_PERMISSIONS);

        flashBtn.setOnClickListener(v -> {
            flashState = (flashState + 1) % 3;
            flashBtn.setImageResource(new int[]{
                    R.drawable.flash_auto, R.drawable.flash_on, R.drawable.flash_off
            }[flashState]);
            if (camera != null) {
                camera.getCameraControl().enableTorch(flashState == 1);
            }
        });

        switchBtn.setOnClickListener(v -> {
            isFront = !isFront;
            startCamera();
        });

        timerBtn.setOnClickListener(v -> {
            timerSeconds = (timerSeconds == 0) ? 3 : (timerSeconds == 3) ? 10 : 0;
            Toast.makeText(this, "Timer: " + (timerSeconds == 0 ? "Off" : timerSeconds + "s"), Toast.LENGTH_SHORT).show();
        });

        videoBtn.setOnClickListener(v -> {
            isVideoMode = true;
            videoBtn.setTextColor(getColor(R.color.teal_200));
            photoBtn.setTextColor(getColor(R.color.white));
        });

        photoBtn.setOnClickListener(v -> {
            isVideoMode = false;
            photoBtn.setTextColor(getColor(R.color.teal_200));
            videoBtn.setTextColor(getColor(R.color.white));
        });

        captureBtn.setOnClickListener(v -> {
            if (isVideoMode) {
                if (!isRecording) startVideoRecording();
                else stopVideoRecording();
            } else {
                if (timerSeconds > 0) {
                    timerCountdown.setText(String.valueOf(timerSeconds));
                    timerCountdown.setVisibility(TextView.VISIBLE);
                    new CountDownTimer(timerSeconds * 1000, 1000) {
                        public void onTick(long ms) {
                            timerCountdown.setText(String.valueOf(ms / 1000));
                        }
                        public void onFinish() {
                            timerCountdown.setVisibility(TextView.GONE);
                            capturePhoto();
                        }
                    }.start();
                } else {
                    capturePhoto();
                }
            }
        });

        zoomSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean u) {
                if (camera != null) {
                    float zoomRatio = 0.5f + (p / 100f) * 4.5f;
                    camera.getCameraControl().setZoomRatio(zoomRatio);
                }
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {}
        });
    }

    private boolean allPermissionsGranted() {
        for (String p : REQUIRED_PERMISSIONS)
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED)
                return false;
        return true;
    }

    @Override
    public void onRequestPermissionsResult(int code, @NonNull String[] p, @NonNull int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (code == REQUEST_CODE_PERMISSIONS && allPermissionsGranted()) startCamera();
        else finish();
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> f = ProcessCameraProvider.getInstance(this);
        f.addListener(() -> {
            try {
                ProcessCameraProvider p = f.get();
                p.unbindAll();

                CameraSelector sel = isFront ? CameraSelector.DEFAULT_FRONT_CAMERA : CameraSelector.DEFAULT_BACK_CAMERA;
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());

                imageCapture = new ImageCapture.Builder()
                        .setFlashMode(getFlashMode())
                        .build();

                recorder = new Recorder.Builder()
                        .setQualitySelector(QualitySelector.from(Quality.HIGHEST))
                        .build();
                videoCapture = VideoCapture.withOutput(recorder);

                camera = p.bindToLifecycle(this, sel, preview, imageCapture, videoCapture);
                camera.getCameraControl().enableTorch(false);

            } catch (Exception e) {
                Toast.makeText(this, "Camera Error", Toast.LENGTH_SHORT).show();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private int getFlashMode() {
        return new int[]{
                ImageCapture.FLASH_MODE_AUTO,
                ImageCapture.FLASH_MODE_ON,
                ImageCapture.FLASH_MODE_OFF
        }[flashState];
    }

    private void capturePhoto() {
        String name = "IMG_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            values.put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/CustomCamera");

        ImageCapture.OutputFileOptions opt = new ImageCapture.OutputFileOptions.Builder(
                getContentResolver(), MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values).build();

        imageCapture.takePicture(opt, ContextCompat.getMainExecutor(this), new ImageCapture.OnImageSavedCallback() {
            public void onImageSaved(@NonNull ImageCapture.OutputFileResults out) {
                Toast.makeText(MainActivity.this, "Photo Saved", Toast.LENGTH_SHORT).show();
                if (out.getSavedUri() != null) {
                    try (InputStream in = getContentResolver().openInputStream(out.getSavedUri())) {
                        Bitmap bm = BitmapFactory.decodeStream(in);
                        imageBtn.setImageBitmap(bm);
                    } catch (Exception e) { e.printStackTrace(); }
                }
            }
            public void onError(@NonNull ImageCaptureException e) {
                Toast.makeText(MainActivity.this, "Capture Error", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void startVideoRecording() {
        String name = "VID_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            values.put(MediaStore.Video.Media.RELATIVE_PATH, "DCIM/CustomCamera");

        MediaStoreOutputOptions opt = new MediaStoreOutputOptions.Builder(
                getContentResolver(), MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
                .setContentValues(values).build();

        activeRecording = videoCapture.getOutput()
                .prepareRecording(this, opt)
                .withAudioEnabled()
                .start(ContextCompat.getMainExecutor(this), ev -> {
                    if (ev instanceof VideoRecordEvent.Start) {
                        isRecording = true;
                        recordingIndicator.setText("● REC");
                        recordingIndicator.setVisibility(TextView.VISIBLE);
                    } else if (ev instanceof VideoRecordEvent.Finalize) {
                        isRecording = false;
                        recordingIndicator.setVisibility(TextView.GONE);
                        Toast.makeText(this, "Video Saved", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void stopVideoRecording() {
        if (activeRecording != null) {
            activeRecording.stop();
            activeRecording = null;
        }
    }
}
