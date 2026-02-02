package com.cmhl.chatta.twiliovideo;

import android.Manifest;
import android.content.Intent;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;

@CapacitorPlugin(
    name = "CapacitorTwilioVideo",
    permissions = {
        @Permission(strings = { Manifest.permission.CAMERA }, alias = "camera"),
        @Permission(strings = { Manifest.permission.RECORD_AUDIO }, alias = "microphone")
    }
)
public class TwilioVideoPlugin extends Plugin {

    private static TwilioVideoPlugin instance;

    @Override
    public void load() {
        super.load();
        instance = this;
    }

    @Override
    protected void handleOnDestroy() {
        super.handleOnDestroy();
        instance = null;
    }

    static void sendEvent(String eventName, JSObject data) {
        if (instance != null) {
            instance.notifyListeners("roomEvent", data);
        }
    }

    @PluginMethod
    public void openRoom(PluginCall call) {

        String token = call.getString("token");
        String roomName = call.getString("roomName");

        if (token == null || roomName == null) {
            call.reject("Missing required parameters: token and roomName");
            return;
        }

        Intent intent = new Intent(getContext(), TwilioVideoActivity.class);
        intent.putExtra("token", token);
        intent.putExtra("roomName", roomName);
        getActivity().startActivity(intent);

        call.resolve();
    }

    @PluginMethod
    public void closeRoom(PluginCall call) {
        TwilioVideoActivity currentActivity = TwilioVideoActivity.getInstance();
        if (currentActivity != null) {
            currentActivity.disconnectWithCallback(() -> {
                currentActivity.finish();
                call.resolve();
            });
        } else {
            call.resolve();
        }
    }
}
