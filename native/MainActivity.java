package com.apinan.audioconverter;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(SafBridge.class);
        super.onCreate(savedInstanceState);
    }
}
