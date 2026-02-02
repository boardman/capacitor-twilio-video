package com.cmhl.chatta.twiliovideo;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageButton;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.getcapacitor.JSObject;
import com.twilio.video.Camera2Capturer;
import com.twilio.video.ConnectOptions;
import com.twilio.video.LocalAudioTrack;
import com.twilio.video.LocalVideoTrack;
import com.twilio.video.RemoteAudioTrack;
import com.twilio.video.RemoteAudioTrackPublication;
import com.twilio.video.RemoteDataTrack;
import com.twilio.video.RemoteDataTrackPublication;
import com.twilio.video.RemoteParticipant;
import com.twilio.video.RemoteVideoTrack;
import com.twilio.video.RemoteVideoTrackPublication;
import com.twilio.video.Room;
import com.twilio.video.TwilioException;
import com.twilio.video.Video;
import com.twilio.video.VideoView;

import android.os.Handler;
import android.os.Looper;

import java.util.Collections;
import java.util.List;

public class TwilioVideoActivity extends AppCompatActivity {

    private static final String TAG = "TwilioVideoActivity";
    private static final int PERMISSIONS_REQUEST_CODE = 100;
    private static TwilioVideoActivity instance;

    private String token;
    private String roomName;

    private Room room;
    private LocalAudioTrack localAudioTrack;
    private LocalVideoTrack localVideoTrack;
    private Camera2Capturer cameraCapturer;
    private RemoteParticipant remoteParticipant;

    private VideoView remoteVideoView;
    private VideoView localVideoView;
    private ImageButton hangUpButton;
    private ImageButton muteButton;
    private ImageButton switchCameraButton;
    private ImageButton videoToggleButton;

    private boolean isMuted = false;
    private boolean isVideoEnabled = true;
    private boolean isFrontCamera = true;
    private Runnable disconnectCallback;
    private final Handler handler = new Handler(Looper.getMainLooper());

    static TwilioVideoActivity getInstance() {
        return instance;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        instance = this;

        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN |
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        );

        setContentView(getResources().getIdentifier("activity_twilio_video", "layout", getPackageName()));

        token = getIntent().getStringExtra("token");
        roomName = getIntent().getStringExtra("roomName");

        initViews();
        checkPermissionsAndConnect();
    }

    private void initViews() {
        remoteVideoView = findViewById(getResId("id", "remote_video_view"));
        localVideoView = findViewById(getResId("id", "local_video_view"));
        hangUpButton = findViewById(getResId("id", "btn_hang_up"));
        muteButton = findViewById(getResId("id", "btn_mute"));
        switchCameraButton = findViewById(getResId("id", "btn_switch_camera"));
        videoToggleButton = findViewById(getResId("id", "btn_video_toggle"));

        hangUpButton.setOnClickListener(v -> {
            sendEvent("HANG_UP", null);
        });

        muteButton.setOnClickListener(v -> toggleMute());
        switchCameraButton.setOnClickListener(v -> switchCamera());
        videoToggleButton.setOnClickListener(v -> toggleVideo());
    }

    private int getResId(String type, String name) {
        return getResources().getIdentifier(name, type, getPackageName());
    }

    // MARK: - Permissions

    private void checkPermissionsAndConnect() {
        boolean cameraGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
        boolean audioGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;

        if (cameraGranted && audioGranted) {
            startLocalMediaAndConnect();
        } else {
            ActivityCompat.requestPermissions(this,
                new String[] { Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO },
                PERMISSIONS_REQUEST_CODE);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSIONS_REQUEST_CODE) {
            boolean allGranted = true;
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) {
                    allGranted = false;
                    break;
                }
            }
            if (allGranted) {
                startLocalMediaAndConnect();
            } else {
                sendEvent("PERMISSIONS_REQUIRED", null);
                finish();
            }
        }
    }

    // MARK: - Media & Connect

    private void startLocalMediaAndConnect() {
        localAudioTrack = LocalAudioTrack.create(this, true);

        String frontCameraId = getFrontCameraId();
        if (frontCameraId != null) {
            cameraCapturer = new Camera2Capturer(this, frontCameraId);
            localVideoTrack = LocalVideoTrack.create(this, true, cameraCapturer);
            if (localVideoTrack != null) {
                localVideoTrack.addSink(localVideoView);
            }
        }

        connect();
    }

    private String getFrontCameraId() {
        try {
            android.hardware.camera2.CameraManager manager =
                (android.hardware.camera2.CameraManager) getSystemService(CAMERA_SERVICE);
            for (String id : manager.getCameraIdList()) {
                android.hardware.camera2.CameraCharacteristics chars = manager.getCameraCharacteristics(id);
                Integer facing = chars.get(android.hardware.camera2.CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == android.hardware.camera2.CameraCharacteristics.LENS_FACING_FRONT) {
                    return id;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error getting front camera", e);
        }
        return null;
    }

    private String getBackCameraId() {
        try {
            android.hardware.camera2.CameraManager manager =
                (android.hardware.camera2.CameraManager) getSystemService(CAMERA_SERVICE);
            for (String id : manager.getCameraIdList()) {
                android.hardware.camera2.CameraCharacteristics chars = manager.getCameraCharacteristics(id);
                Integer facing = chars.get(android.hardware.camera2.CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == android.hardware.camera2.CameraCharacteristics.LENS_FACING_BACK) {
                    return id;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error getting back camera", e);
        }
        return null;
    }

    private void connect() {
        ConnectOptions.Builder builder = new ConnectOptions.Builder(token)
            .roomName(roomName);

        if (localAudioTrack != null) {
            builder.audioTracks(Collections.singletonList(localAudioTrack));
        }
        if (localVideoTrack != null) {
            builder.videoTracks(Collections.singletonList(localVideoTrack));
        }

        room = Video.connect(this, builder.build(), roomListener);
        sendEvent("OPENED", null);
    }

    // MARK: - Button Actions

    private void toggleMute() {
        isMuted = !isMuted;
        if (localAudioTrack != null) {
            localAudioTrack.enable(!isMuted);
        }
        muteButton.setImageResource(getResId("drawable",
            isMuted ? "ic_mic_off" : "ic_mic_on"));
        muteButton.setSelected(isMuted);
    }

    private void toggleVideo() {
        isVideoEnabled = !isVideoEnabled;
        if (localVideoTrack != null) {
            localVideoTrack.enable(isVideoEnabled);
        }
        videoToggleButton.setImageResource(getResId("drawable",
            isVideoEnabled ? "ic_video_on" : "ic_video_off"));
        videoToggleButton.setSelected(!isVideoEnabled);
    }

    private void switchCamera() {
        if (cameraCapturer == null) return;

        String newCameraId = isFrontCamera ? getBackCameraId() : getFrontCameraId();
        if (newCameraId != null) {
            cameraCapturer.switchCamera(newCameraId);
            isFrontCamera = !isFrontCamera;
        }
    }

    // MARK: - Cleanup

    void disconnectAndFinish() {
        disconnectWithCallback(this::finish);
    }

    void disconnectWithCallback(Runnable callback) {
        // Must run on main thread - Twilio SDK delivers callbacks on main thread
        // and plugin methods may be called from background threads
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post(() -> disconnectWithCallback(callback));
            return;
        }

        if (room != null) {
            disconnectCallback = callback;
            room.disconnect();

            // Safety timeout: if onDisconnected doesn't fire within 3 seconds,
            // force cleanup so the UI isn't stuck
            handler.postDelayed(this::completeDisconnect, 3000);
        } else {
            cleanupLocalMedia();
            if (callback != null) {
                callback.run();
            }
        }
    }

    private void completeDisconnect() {
        handler.removeCallbacksAndMessages(null);
        cleanupLocalMedia();
        room = null;
        remoteParticipant = null;
        Runnable callback = disconnectCallback;
        disconnectCallback = null;
        if (callback != null) {
            callback.run();
        }
    }

    private void cleanupLocalMedia() {
        if (localAudioTrack != null) {
            localAudioTrack.release();
            localAudioTrack = null;
        }
        if (localVideoTrack != null) {
            localVideoTrack.release();
            localVideoTrack = null;
        }
        cameraCapturer = null;
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (room != null) {
            room.disconnect();
        }
        cleanupLocalMedia();
        room = null;
        instance = null;
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // Ignore back button - user must use hang up
    }

    // MARK: - Event Helper

    private static void sendEvent(String event, JSObject extra) {
        JSObject data = (extra != null) ? extra : new JSObject();
        data.put("event", event);
        TwilioVideoPlugin.sendEvent(event, data);
    }

    // MARK: - Room Listener

    private final Room.Listener roomListener = new Room.Listener() {

        @Override
        public void onConnected(@NonNull Room room) {
            JSObject data = new JSObject();
            data.put("roomName", room.getName());
            data.put("roomSid", room.getSid());
            sendEvent("CONNECTED", data);

            List<RemoteParticipant> participants = room.getRemoteParticipants();
            if (!participants.isEmpty()) {
                remoteParticipant = participants.get(0);
                addRemoteParticipantListeners(remoteParticipant);
                JSObject pData = new JSObject();
                pData.put("participantSid", remoteParticipant.getSid());
                sendEvent("PARTICIPANT_CONNECTED", pData);
            }
        }

        @Override
        public void onConnectFailure(@NonNull Room room, @NonNull TwilioException error) {
            JSObject data = new JSObject();
            data.put("error", error.getMessage());
            sendEvent("CONNECT_FAILURE", data);
        }

        @Override
        public void onReconnecting(@NonNull Room room, @NonNull TwilioException error) {
            JSObject data = new JSObject();
            data.put("error", error.getMessage());
            sendEvent("RECONNECTING", data);
        }

        @Override
        public void onReconnected(@NonNull Room room) {
            sendEvent("RECONNECTED", null);
        }

        @Override
        public void onDisconnected(@NonNull Room room, TwilioException error) {
            if (error != null) {
                JSObject data = new JSObject();
                data.put("error", error.getMessage());
                sendEvent("DISCONNECTED_WITH_ERROR", data);
            } else {
                sendEvent("DISCONNECTED", null);
            }
            completeDisconnect();
        }

        @Override
        public void onParticipantConnected(@NonNull Room room, @NonNull RemoteParticipant participant) {
            if (remoteParticipant == null) {
                remoteParticipant = participant;
                addRemoteParticipantListeners(participant);
            }
            JSObject data = new JSObject();
            data.put("participantSid", participant.getSid());
            sendEvent("PARTICIPANT_CONNECTED", data);
        }

        @Override
        public void onParticipantDisconnected(@NonNull Room room, @NonNull RemoteParticipant participant) {
            if (remoteParticipant != null && remoteParticipant.getSid().equals(participant.getSid())) {
                // Remove video renderers
                for (RemoteVideoTrackPublication pub : participant.getRemoteVideoTracks()) {
                    RemoteVideoTrack track = pub.getRemoteVideoTrack();
                    if (track != null) {
                        track.removeSink(remoteVideoView);
                    }
                }
                remoteParticipant = null;
            }
            JSObject data = new JSObject();
            data.put("participantSid", participant.getSid());
            sendEvent("PARTICIPANT_DISCONNECTED", data);
        }

        @Override
        public void onRecordingStarted(@NonNull Room room) {}

        @Override
        public void onRecordingStopped(@NonNull Room room) {}
    };

    // MARK: - Remote Participant Listener

    private void addRemoteParticipantListeners(RemoteParticipant participant) {
        participant.setListener(remoteParticipantListener);
    }

    private final RemoteParticipant.Listener remoteParticipantListener = new RemoteParticipant.Listener() {

        @Override
        public void onVideoTrackSubscribed(@NonNull RemoteParticipant participant, @NonNull RemoteVideoTrackPublication publication, @NonNull RemoteVideoTrack track) {
            track.addSink(remoteVideoView);
        }

        @Override
        public void onVideoTrackUnsubscribed(@NonNull RemoteParticipant participant, @NonNull RemoteVideoTrackPublication publication, @NonNull RemoteVideoTrack track) {
            track.removeSink(remoteVideoView);
        }

        @Override
        public void onAudioTrackSubscribed(@NonNull RemoteParticipant participant, @NonNull RemoteAudioTrackPublication publication, @NonNull RemoteAudioTrack track) {}

        @Override
        public void onAudioTrackUnsubscribed(@NonNull RemoteParticipant participant, @NonNull RemoteAudioTrackPublication publication, @NonNull RemoteAudioTrack track) {}

        @Override
        public void onAudioTrackPublished(@NonNull RemoteParticipant participant, @NonNull RemoteAudioTrackPublication publication) {}

        @Override
        public void onAudioTrackUnpublished(@NonNull RemoteParticipant participant, @NonNull RemoteAudioTrackPublication publication) {}

        @Override
        public void onVideoTrackPublished(@NonNull RemoteParticipant participant, @NonNull RemoteVideoTrackPublication publication) {}

        @Override
        public void onVideoTrackUnpublished(@NonNull RemoteParticipant participant, @NonNull RemoteVideoTrackPublication publication) {}

        @Override
        public void onDataTrackSubscribed(@NonNull RemoteParticipant participant, @NonNull RemoteDataTrackPublication publication, @NonNull RemoteDataTrack track) {}

        @Override
        public void onDataTrackUnsubscribed(@NonNull RemoteParticipant participant, @NonNull RemoteDataTrackPublication publication, @NonNull RemoteDataTrack track) {}

        @Override
        public void onDataTrackPublished(@NonNull RemoteParticipant participant, @NonNull RemoteDataTrackPublication publication) {}

        @Override
        public void onDataTrackUnpublished(@NonNull RemoteParticipant participant, @NonNull RemoteDataTrackPublication publication) {}

        @Override
        public void onAudioTrackEnabled(@NonNull RemoteParticipant participant, @NonNull RemoteAudioTrackPublication publication) {}

        @Override
        public void onAudioTrackDisabled(@NonNull RemoteParticipant participant, @NonNull RemoteAudioTrackPublication publication) {}

        @Override
        public void onVideoTrackEnabled(@NonNull RemoteParticipant participant, @NonNull RemoteVideoTrackPublication publication) {}

        @Override
        public void onVideoTrackDisabled(@NonNull RemoteParticipant participant, @NonNull RemoteVideoTrackPublication publication) {}

        @Override
        public void onAudioTrackSubscriptionFailed(@NonNull RemoteParticipant participant, @NonNull RemoteAudioTrackPublication publication, @NonNull TwilioException error) {}

        @Override
        public void onVideoTrackSubscriptionFailed(@NonNull RemoteParticipant participant, @NonNull RemoteVideoTrackPublication publication, @NonNull TwilioException error) {}

        @Override
        public void onDataTrackSubscriptionFailed(@NonNull RemoteParticipant participant, @NonNull RemoteDataTrackPublication publication, @NonNull TwilioException error) {}

        @Override
        public void onNetworkQualityLevelChanged(@NonNull RemoteParticipant participant, @NonNull com.twilio.video.NetworkQualityLevel level) {}
    };
}
